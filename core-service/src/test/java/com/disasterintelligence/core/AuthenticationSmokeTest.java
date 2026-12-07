package com.disasterintelligence.core;

import com.disasterintelligence.core.auth.AuthRequest;
import com.disasterintelligence.core.sos.SosQueuePublisher;
import com.disasterintelligence.core.sos.SosReportMessage;
import com.disasterintelligence.core.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.mockito.ArgumentCaptor;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;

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

    @MockitoBean
    private SosQueuePublisher sosQueuePublisher;

    @Test
    void citizenCanRegisterLoginRefreshAndIsDeniedAdminAccess() throws Exception {
        String email = "citizen-" + UUID.randomUUID() + "@example.test";
        String password = "safe-example-password";

        JsonNode registered = register(email, password);
        String storedPassword = users.findByEmail(email).orElseThrow().getPassword();
        assertNotEquals(password, storedPassword);
        assertTrue(storedPassword.startsWith("$2"));

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AuthRequest(email, password))))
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
                        .header(
                                "Authorization",
                                "Bearer " + registered.path("accessToken").asText()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/admin/ping")
                        .header(
                                "Authorization",
                                "Bearer " + loggedIn.path("refreshToken").asText()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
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
    void passwordOverBcryptByteLimitIsRejected() throws Exception {
        mockMvc.perform(post("/api/auth/register")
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

    private JsonNode register(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AuthRequest(email, password))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
