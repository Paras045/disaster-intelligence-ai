package com.disasterintelligence.core;

import com.disasterintelligence.core.auth.AuthRequest;
import com.disasterintelligence.core.auth.AuthResponse;
import com.disasterintelligence.core.auth.JwtTokenService;
import com.disasterintelligence.core.alerts.AlertRepository;
import com.disasterintelligence.core.shelter.Shelter;
import com.disasterintelligence.core.shelter.ShelterRepository;
import com.disasterintelligence.core.shelter.ShelterRequest;
import com.disasterintelligence.core.sos.IncidentStatusHistoryRepository;
import com.disasterintelligence.core.sos.IncidentUrgencyHistoryRepository;
import com.disasterintelligence.core.sos.SosCategory;
import com.disasterintelligence.core.sos.SosIncident;
import com.disasterintelligence.core.sos.SosIncidentRepository;
import com.disasterintelligence.core.sos.SosIncidentStatus;
import com.disasterintelligence.core.sos.SosQueuePublisher;
import com.disasterintelligence.core.sos.SosReportMessage;
import com.disasterintelligence.core.sos.SosReportProcessor;
import com.disasterintelligence.core.sos.SosReportRepository;
import com.disasterintelligence.core.sos.SosStatusUpdateRequest;
import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import com.disasterintelligence.core.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "sos.queue.consumer-enabled=false")
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class CoreServicePostgresIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> DATABASE =
            new PostgreSQLContainer<>("postgis/postgis:16-3.4")
                    .withDatabaseName("disaster_intelligence")
                    .withUsername("test")
                    .withPassword("test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ShelterRepository shelterRepository;

    @Autowired
    private AlertRepository alertRepository;

    @Autowired
    private SosReportProcessor sosReportProcessor;

    @Autowired
    private SosIncidentRepository sosIncidentRepository;

    @Autowired
    private SosReportRepository sosReportRepository;

    @Autowired
    private IncidentStatusHistoryRepository incidentStatusHistoryRepository;

    @Autowired
    private IncidentUrgencyHistoryRepository incidentUrgencyHistoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService jwtTokenService;

    @MockitoBean
    private SosQueuePublisher sosQueuePublisher;

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
        registry.add("spring.datasource.username", DATABASE::getUsername);
        registry.add("spring.datasource.password", DATABASE::getPassword);
    }

    @Test
    void healthEndpointReportsUpWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void actuatorHealthDetailEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health/details"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void otherActuatorEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/beans"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void migrationSeedsAllRiverStations() {
        Integer stationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM river_stations",
                Integer.class
        );
        assertEquals(93, stationCount);
    }

    @Test
    void activeAlertDedupeKeyAllowsOnlyOneAlertRow() {
        UUID alertId = UUID.randomUUID();
        String dedupeKey = "test-alert:" + UUID.randomUUID();
        Instant issuedAt = Instant.parse("2026-12-07T10:00:00Z");
        int firstInsert = alertRepository.insertActiveIfAbsent(
                alertId,
                "Test alert",
                "Test description",
                "WARNING",
                -0.1,
                51.5,
                issuedAt,
                "TEST_ALERT",
                dedupeKey
        );
        int duplicateInsert = alertRepository.insertActiveIfAbsent(
                UUID.randomUUID(),
                "Duplicate test alert",
                "Duplicate test description",
                "WARNING",
                -0.1,
                51.5,
                issuedAt,
                "TEST_ALERT",
                dedupeKey
        );

        assertEquals(1, firstInsert);
        assertEquals(0, duplicateInsert);
        assertEquals(
                1,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM alerts WHERE dedupe_key = ?",
                        Integer.class,
                        dedupeKey
                )
        );
    }

    @Test
    void analyticsProxyRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/analytics/summary"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void registerLoginAndRefreshWorkWithPostgis() throws Exception {
        String email = "citizen-" + UUID.randomUUID() + "@example.test";
        String password = "safe-example-password";
        JsonNode registered = register(email, password);
        org.junit.jupiter.api.Assertions.assertFalse(
                registered.path("accessToken").asText().isBlank()
        );

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AuthRequest(email, password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        JsonNode loggedIn = objectMapper.readTree(loginResult.getResponse().getContentAsString());

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of(
                                        "refreshToken",
                                        loggedIn.path("refreshToken").asText()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty());
    }

    @Test
    void citizenCannotAccessAdminEndpoint() throws Exception {
        String email = "citizen-" + UUID.randomUUID() + "@example.test";
        String accessToken = register(email, "safe-example-password")
                .path("accessToken")
                .asText();

        mockMvc.perform(get("/api/admin/ping")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AuthRequest(email, "safe-example-password"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode tokens = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        mockMvc.perform(get("/api/admin/ping")
                        .header(
                                "Authorization",
                                "Bearer " + tokens.path("refreshToken").asText()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void citizenCannotManageShelters() throws Exception {
        String email = "citizen-" + UUID.randomUUID() + "@example.test";
        String accessToken = register(email, "safe-example-password")
                .path("accessToken")
                .asText();

        mockMvc.perform(get("/api/shelters")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void shelterManagerCanCreateReadUpdateAndDeleteShelter() throws Exception {
        ShelterRequest request = new ShelterRequest(
                "Test shelter",
                "1 Test Street",
                BigDecimal.valueOf(51.5),
                BigDecimal.valueOf(-0.1),
                20,
                10,
                null,
                14,
                100,
                2,
                20
        );
        String json = objectMapper.writeValueAsString(request);
        MvcResult created = mockMvc.perform(post("/api/shelters")
                        .with(user("manager").roles("SHELTER_MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.availableBeds").value(10))
                .andExpect(jsonPath("$.foodPacketsCurrent").value(14))
                .andExpect(jsonPath("$.medicalKitsCapacity").value(20))
                .andReturn();
        UUID id = UUID.fromString(objectMapper.readTree(
                created.getResponse().getContentAsString()).path("id").asText());

        mockMvc.perform(get("/api/shelters/{id}", id)
                        .with(user("manager").roles("SHELTER_MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Test shelter"));

        ShelterRequest updatedRequest = new ShelterRequest(
                "Updated shelter",
                "2 Test Street",
                BigDecimal.valueOf(51.5),
                BigDecimal.valueOf(-0.1),
                20,
                9,
                null,
                15,
                100,
                3,
                20
        );
        mockMvc.perform(put("/api/shelters/{id}", id)
                        .with(user("manager").roles("SHELTER_MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updatedRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableBeds").value(9))
                .andExpect(jsonPath("$.foodPacketsCurrent").value(15))
                .andExpect(jsonPath("$.medicalKitsCurrent").value(3));

        mockMvc.perform(delete("/api/shelters/{id}", id)
                        .with(user("manager").roles("SHELTER_MANAGER")))
                .andExpect(status().isNoContent());
    }

    @Test
    void shelterManagerCannotExceedDeclaredKitCapacity() throws Exception {
        ShelterRequest request = new ShelterRequest(
                "Invalid inventory shelter",
                "3 Test Street",
                BigDecimal.valueOf(51.5),
                BigDecimal.valueOf(-0.1),
                20,
                10,
                null,
                101,
                100,
                null,
                null
        );
        mockMvc.perform(post("/api/shelters")
                        .with(user("manager").roles("SHELTER_MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void nearbyEndpointIsPublicAndReturnsOnlyOpenSheltersByDistance() throws Exception {
        shelterRepository.saveAndFlush(shelter(
                "Nearby open", -0.101, 51.5, 10, 4));
        shelterRepository.saveAndFlush(shelter(
                "Farther open", -0.11, 51.5, 10, 2));
        shelterRepository.saveAndFlush(shelter(
                "Nearby full", -0.1005, 51.5, 10, 0));

        mockMvc.perform(get("/api/shelters/nearby")
                        .param("latitude", "51.5")
                        .param("longitude", "-0.1")
                        .param("radiusMeters", "2000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Nearby open"))
                .andExpect(jsonPath("$[1].name").value("Farther open"));
    }

    @Test
    void concurrentReservationsNeverOverbookShelterBeds() throws Exception {
        Shelter shelter = shelter("Reservation shelter", 0, 0, 10, 10);
        shelterRepository.saveAndFlush(shelter);

        int requestCount = 50;
        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        CountDownLatch ready = new CountDownLatch(requestCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> responses = new ArrayList<>();
        try {
            for (int i = 0; i < requestCount; i++) {
                responses.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Reservation requests did not start");
                    }
                    return mockMvc.perform(post("/api/shelters/{id}/reserve-beds", shelter.getId())
                                    .with(user("manager").roles("SHELTER_MANAGER"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"count\":1}"))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }

            assertTrue(ready.await(30, TimeUnit.SECONDS));
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> response : responses) {
                statuses.add(response.get(60, TimeUnit.SECONDS));
            }
            assertEquals(10, statuses.stream().filter(status -> status == 200).count());
            assertEquals(40, statuses.stream().filter(status -> status == 409).count());
            assertEquals(0, shelterRepository.findById(shelter.getId())
                    .orElseThrow().getAvailableBeds());

            mockMvc.perform(post("/api/shelters/{id}/reserve-beds", shelter.getId())
                            .with(user("manager").roles("SHELTER_MANAGER"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"count\":1}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INSUFFICIENT_BEDS"));
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void sosReportsWithinFortyMetersMergeAndEscalateUrgency() {
        UUID firstIncidentId = sosReportProcessor.process(report(
                SosCategory.FOOD_WATER, 0, 0, 2, null));
        UUID mergedIncidentId = sosReportProcessor.process(report(
                SosCategory.FOOD_WATER, 0, 0.00036, 3, null));

        assertEquals(firstIncidentId, mergedIncidentId);
        SosIncident incident = sosIncidentRepository.findById(firstIncidentId).orElseThrow();
        assertEquals(5L, incident.getAffectedCount());
        assertEquals("HIGH", incident.getUrgency().name());
        assertEquals(2, sosReportRepository.findByIncidentIdOrderByCreatedAtAsc(
                firstIncidentId).size());
        assertEquals(1, incidentUrgencyHistoryRepository
                .findByIncidentIdOrderByChangedAtAsc(firstIncidentId).size());
    }

    @Test
    void sosReportsThreeHundredMetersApartCreateSeparateIncidents() {
        UUID firstIncidentId = sosReportProcessor.process(report(
                SosCategory.POWER_DOWN, 0, 0, 1, null));
        UUID secondIncidentId = sosReportProcessor.process(report(
                SosCategory.POWER_DOWN, 0, 0.0027, 1, null));

        assertNotNull(firstIncidentId);
        assertNotNull(secondIncidentId);
        org.junit.jupiter.api.Assertions.assertNotEquals(firstIncidentId, secondIncidentId);
    }

    @Test
    void sosReportsOfDifferentCategoriesDoNotMerge() {
        UUID medicalIncidentId = sosReportProcessor.process(report(
                SosCategory.MEDICAL, 20, 20, 1, null));
        UUID foodIncidentId = sosReportProcessor.process(report(
                SosCategory.FOOD_WATER, 20, 20, 1, null));

        org.junit.jupiter.api.Assertions.assertNotEquals(medicalIncidentId, foodIncidentId);
    }

    @Test
    void anonymousReportIsStoredAsUnverifiedWithContactPhone() {
        UUID incidentId = sosReportProcessor.process(report(
                SosCategory.MEDICAL, 30, 30, 1, null));

        var storedReport = sosReportRepository
                .findByIncidentIdOrderByCreatedAtAsc(incidentId)
                .get(0);
        assertEquals("+15551234567", storedReport.getPhoneNumber());
        assertTrue(storedReport.getUnverified());
        assertNull(storedReport.getReporterId());
    }

    @Test
    void illegalSosStatusTransitionIsRejected() throws Exception {
        UUID incidentId = sosReportProcessor.process(report(
                SosCategory.FOOD_WATER, 40, 40, 1, null));
        UserAccount admin = userRepository.saveAndFlush(new UserAccount(
                "admin-" + UUID.randomUUID() + "@example.test",
                "test-hash",
                UserRole.COMMAND_ADMIN
        ));
        AuthResponse tokens = jwtTokenService.issueFor(admin);

        mockMvc.perform(patch("/api/sos/incidents/{id}/status", incidentId)
                        .header("Authorization", "Bearer " + tokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SosStatusUpdateRequest(
                                SosIncidentStatus.RESCUED,
                                null,
                                null
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATUS_TRANSITION"));

        assertEquals(SosIncidentStatus.SOS_RECEIVED,
                sosIncidentRepository.findById(incidentId).orElseThrow().getStatus());
        assertTrue(incidentStatusHistoryRepository
                .findByIncidentIdOrderByChangedAtAsc(incidentId).isEmpty());
    }

    @Test
    void sosSubmissionReturnsAcceptedAfterQueueing() throws Exception {
        mockMvc.perform(post("/api/sos")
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

        verify(sosQueuePublisher).publish(any(SosReportMessage.class));
    }

    private SosReportMessage report(
            SosCategory category,
            double latitude,
            double longitude,
            long peopleInGroup,
            UUID reporterId
    ) {
        return new SosReportMessage(
                UUID.randomUUID(),
                reporterId,
                category,
                BigDecimal.valueOf(latitude),
                BigDecimal.valueOf(longitude),
                peopleInGroup,
                "Test notes",
                "+15551234567",
                reporterId == null
        );
    }

    private Shelter shelter(
            String name,
            double longitude,
            double latitude,
            int capacity,
            int availableBeds
    ) {
        GeometryFactory geometryFactory = new GeometryFactory(new PrecisionModel(), 4326);
        Point location = geometryFactory.createPoint(new Coordinate(longitude, latitude));
        return new Shelter(name, "Test address", location, capacity, availableBeds, null);
    }

    private JsonNode register(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AuthRequest(email, password))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    @Test
    void hashColumnsUseVarcharNotChar() {
        // Verify that hash columns are VARCHAR(64) not CHAR(64) to match entity @Column(length = 64)
        // This catches schema mismatches that would cause Hibernate validation failures at startup
        String checkInsPhoneRefHashType = jdbcTemplate.queryForObject(
                "SELECT data_type FROM information_schema.columns " +
                "WHERE table_name = 'check_ins' AND column_name = 'phone_reference_hash'",
                String.class
        );
        assertEquals("character varying", checkInsPhoneRefHashType,
                "check_ins.phone_reference_hash should be VARCHAR not CHAR");

        String checkInsNamePhoneHashType = jdbcTemplate.queryForObject(
                "SELECT data_type FROM information_schema.columns " +
                "WHERE table_name = 'check_ins' AND column_name = 'name_phone_hash'",
                String.class
        );
        assertEquals("character varying", checkInsNamePhoneHashType,
                "check_ins.name_phone_hash should be VARCHAR not CHAR");

        String lookupPhoneHashType = jdbcTemplate.queryForObject(
                "SELECT data_type FROM information_schema.columns " +
                "WHERE table_name = 'public_checkin_lookup_attempts' AND column_name = 'phone_hash'",
                String.class
        );
        assertEquals("character varying", lookupPhoneHashType,
                "public_checkin_lookup_attempts.phone_hash should be VARCHAR not CHAR");

        String lookupIpHashType = jdbcTemplate.queryForObject(
                "SELECT data_type FROM information_schema.columns " +
                "WHERE table_name = 'public_checkin_lookup_attempts' AND column_name = 'ip_hash'",
                String.class
        );
        assertEquals("character varying", lookupIpHashType,
                "public_checkin_lookup_attempts.ip_hash should be VARCHAR not CHAR");

        // Also verify the character_maximum_length is 64 for all
        Integer checkInsPhoneRefHashLength = jdbcTemplate.queryForObject(
                "SELECT character_maximum_length FROM information_schema.columns " +
                "WHERE table_name = 'check_ins' AND column_name = 'phone_reference_hash'",
                Integer.class
        );
        assertEquals(64, checkInsPhoneRefHashLength);

        Integer checkInsNamePhoneHashLength = jdbcTemplate.queryForObject(
                "SELECT character_maximum_length FROM information_schema.columns " +
                "WHERE table_name = 'check_ins' AND column_name = 'name_phone_hash'",
                Integer.class
        );
        assertEquals(64, checkInsNamePhoneHashLength);

        Integer lookupPhoneHashLength = jdbcTemplate.queryForObject(
                "SELECT character_maximum_length FROM information_schema.columns " +
                "WHERE table_name = 'public_checkin_lookup_attempts' AND column_name = 'phone_hash'",
                Integer.class
        );
        assertEquals(64, lookupPhoneHashLength);

        Integer lookupIpHashLength = jdbcTemplate.queryForObject(
                "SELECT character_maximum_length FROM information_schema.columns " +
                "WHERE table_name = 'public_checkin_lookup_attempts' AND column_name = 'ip_hash'",
                Integer.class
        );
        assertEquals(64, lookupIpHashLength);
    }
}
