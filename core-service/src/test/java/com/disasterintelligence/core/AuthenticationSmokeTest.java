package com.disasterintelligence.core;

import com.disasterintelligence.core.auth.AuthRequest;
import com.disasterintelligence.core.auth.JwtTokenService;
import com.disasterintelligence.core.analytics.AnalyticsServiceClient;
import com.disasterintelligence.core.alerts.Alert;
import com.disasterintelligence.core.alerts.AlertRepository;
import com.disasterintelligence.core.checkin.CheckInNotFoundException;
import com.disasterintelligence.core.checkin.PublicCheckInLookupRequest;
import com.disasterintelligence.core.checkin.PublicCheckInResponse;
import com.disasterintelligence.core.checkin.PublicCheckInService;
import com.disasterintelligence.core.shelter.ShelterService;
import com.disasterintelligence.core.sos.SosQueuePublisher;
import com.disasterintelligence.core.sos.SosReportMessage;
import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import com.disasterintelligence.core.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.mockito.ArgumentCaptor;

import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:auth;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "sos.queue.consumer-enabled=false"
})
@AutoConfigureMockMvc
class AuthenticationSmokeTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenService tokens;

    @MockitoBean
    private AnalyticsServiceClient analytics;

    @MockitoBean
    private AlertRepository alerts;

    @MockitoBean
    private PublicCheckInService checkIns;

    @MockitoBean
    private ShelterService shelters;

    @MockitoBean
    private SosQueuePublisher sosQueuePublisher;

    @Test
    void onlyStaffCanLogInAndPublicRegistrationIsDisabled() throws Exception {
        String email = "admin-" + UUID.randomUUID() + "@example.test";
        String password = "safe-example-password";
        UserAccount admin = users.save(new UserAccount(
                email,
                passwordEncoder.encode(password),
                UserRole.COMMAND_ADMIN
        ));

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AuthRequest(email, password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode loggedIn = objectMapper.readTree(loginResult.getResponse().getContentAsString());

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("refreshToken", loggedIn.path("refreshToken").asText()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        mockMvc.perform(get("/api/admin/ping")
                        .header("Authorization", "Bearer " + loggedIn.path("accessToken").asText()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/ping"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        String citizenEmail = "citizen-" + UUID.randomUUID() + "@example.test";
        String citizenPassword = "safe-example-password";
        UserAccount citizen = users.save(new UserAccount(
                citizenEmail,
                passwordEncoder.encode(citizenPassword),
                UserRole.CITIZEN
        ));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AuthRequest(citizenEmail, citizenPassword))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));

        String oldCitizenRefreshToken = tokens.issueFor(citizen).refreshToken();
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("refreshToken", oldCitizenRefreshToken))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AuthRequest(citizenEmail, citizenPassword))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REGISTRATION_DISABLED"));

        mockMvc.perform(get("/api/admin/ping")
                        .header("Authorization", "Bearer " + loggedIn.path("refreshToken").asText()))
                .andExpect(status().isUnauthorized());

        assertNotEquals(password, admin.getPassword());
        assertTrue(admin.getPassword().startsWith("$2"));
    }

    @Test
    void invalidRegistrationReturnsConsistentValidationError() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email","password":"short"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.email").exists())
                .andExpect(jsonPath("$.details.password").exists());
    }

    @Test
    void publicEndpointsWorkWithoutAnAccessToken() throws Exception {
        when(analytics.get("/api/summary"))
                .thenReturn(objectMapper.createObjectNode().put("total_stations", 1));
        when(analytics.post("/predict/stations/{stationName}", "STATION-A"))
                .thenReturn(objectMapper.createObjectNode().put("status", "experimental_forecast"));
        var districtTriggers = objectMapper.createObjectNode();
        districtTriggers.putArray("districts");
        when(analytics.get("/api/triggers/drought/districts"))
                .thenReturn(districtTriggers);
        when(shelters.findNearbyWithOpenBeds(19.5, 75.5, 5000.0))
                .thenReturn(List.of());
        when(alerts.findByStatusOrderByIssuedAtDesc(Alert.ACTIVE))
                .thenReturn(List.of());
        when(checkIns.create(any()))
                .thenReturn(new PublicCheckInResponse(
                        UUID.randomUUID(), "SAFE", Instant.now()));
        when(checkIns.lookup(any(PublicCheckInLookupRequest.class), any()))
                .thenThrow(new CheckInNotFoundException());

        mockMvc.perform(get("/api/analytics/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_stations").value(1));
        mockMvc.perform(post("/api/analytics/predict/stations/STATION-A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("experimental_forecast"));
        mockMvc.perform(get("/api/analytics/triggers/drought/districts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.districts").isArray());
        mockMvc.perform(get("/api/shelters/nearby")
                        .param("latitude", "19.5")
                        .param("longitude", "75.5")
                        .param("radiusMeters", "5000"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/alerts"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/public/check-ins")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Asha Patil",
                                  "phone_number": "+15551234567",
                                  "lat": 19.5,
                                  "lng": 75.5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.referenceId").isNotEmpty());
        mockMvc.perform(post("/api/public/check-ins/lookup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reference_id\":\"" + UUID.randomUUID()
                                + "\",\"phone_number\":\"+15551234567\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CHECK_IN_NOT_FOUND"));
        mockMvc.perform(get("/api/public/check-ins/lookup"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(post("/api/public/uploads"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/incidents/map"))
                .andExpect(status().isNotFound());
    }

    @Test
    void protectedEndpointsReturnUnauthorizedWithoutTokenAndForbiddenForWrongRoles()
            throws Exception {
        UUID incidentId = UUID.randomUUID();
        mockMvc.perform(get("/api/admin/ping"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/shelters"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/sos/incidents/{id}", incidentId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/sos/incidents/{id}/status", incidentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"TEAM_DISPATCHED"}
                                """))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/sos/incidents/{id}/urgency", incidentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"urgency":"HIGH","reason":"Verified update"}
                                """))
                .andExpect(status().isUnauthorized());

        String rescueToken = accessToken(UserRole.RESCUE_TEAM);
        String shelterManagerToken = accessToken(UserRole.SHELTER_MANAGER);
        mockMvc.perform(get("/api/admin/ping")
                        .header("Authorization", "Bearer " + rescueToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/shelters")
                        .header("Authorization", "Bearer " + rescueToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/sos/incidents/{id}/status", incidentId)
                        .header("Authorization", "Bearer " + shelterManagerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"TEAM_DISPATCHED"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/sos/incidents/{id}", incidentId)
                        .header("Authorization", "Bearer " + shelterManagerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/sos/incidents/{id}/urgency", incidentId)
                        .header("Authorization", "Bearer " + shelterManagerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"urgency":"HIGH","reason":"Verified update"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void passwordOverBcryptByteLimitIsRejected() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "long-password@example.test",
                                "password", "\u20ac".repeat(25)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void anonymousSosReportReturnsAcceptedAndQueuesUnverifiedReport() throws Exception {
        mockMvc.perform(post("/sos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "MEDICAL",
                                  "lat": 51.5,
                                  "lng": -0.1,
                                  "people_in_group": 2,
                                  "notes": "Need assistance",
                                  "phone_number": "+15551234567"
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.reportId").isNotEmpty())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        ArgumentCaptor<SosReportMessage> message =
                ArgumentCaptor.forClass(SosReportMessage.class);
        verify(sosQueuePublisher).publish(message.capture());
        assertTrue(message.getValue().unverified());
        assertNull(message.getValue().reporterId());
    }

    @Test
    void sosReportRequiresContactPhone() throws Exception {
        mockMvc.perform(post("/api/sos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "MEDICAL",
                                  "lat": 51.5,
                                  "lng": -0.1,
                                  "people_in_group": 2
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    private String accessToken(UserRole role) {
        UserAccount user = new UserAccount(
                role.name().toLowerCase() + "@example.test",
                "not-used-for-bearer-token-test",
                role
        );
        return tokens.issueFor(user).accessToken();
    }
}
