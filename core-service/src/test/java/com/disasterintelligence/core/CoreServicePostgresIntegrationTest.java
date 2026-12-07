package com.disasterintelligence.core;

import com.disasterintelligence.core.auth.AuthRequest;
import com.disasterintelligence.core.shelter.Shelter;
import com.disasterintelligence.core.shelter.ShelterRepository;
import com.disasterintelligence.core.shelter.ShelterRequest;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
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
    private ObjectMapper objectMapper;

    @Autowired
    private ShelterRepository shelterRepository;

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
        registry.add("spring.datasource.username", DATABASE::getUsername);
        registry.add("spring.datasource.password", DATABASE::getPassword);
    }

    @Test
    void healthEndpointReportsUpWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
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
                null
        );
        String json = objectMapper.writeValueAsString(request);
        MvcResult created = mockMvc.perform(post("/api/shelters")
                        .with(user("manager").roles("SHELTER_MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.availableBeds").value(10))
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
                null
        );
        mockMvc.perform(put("/api/shelters/{id}", id)
                        .with(user("manager").roles("SHELTER_MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updatedRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableBeds").value(9));

        mockMvc.perform(delete("/api/shelters/{id}", id)
                        .with(user("manager").roles("SHELTER_MANAGER")))
                .andExpect(status().isNoContent());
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
}
