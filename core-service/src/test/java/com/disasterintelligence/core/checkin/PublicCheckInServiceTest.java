package com.disasterintelligence.core.checkin;

import com.disasterintelligence.core.shelter.Shelter;
import com.disasterintelligence.core.shelter.ShelterRepository;
import com.disasterintelligence.core.sos.SosRateLimiter;
import com.disasterintelligence.core.web.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class PublicCheckInServiceTest {

    private static final String PHONE = "+15551234567";
    private static final GeometryFactory GEOMETRY_FACTORY =
            new GeometryFactory(new PrecisionModel(), 4326);

    @Mock
    private CheckInRepository checkIns;
    @Mock
    private PublicCheckInLookupAttemptRepository lookupAttempts;
    @Mock
    private ShelterRepository shelters;
    @Mock
    private SosRateLimiter rateLimiter;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private PublicCheckInService service;

    @BeforeEach
    void setUp() {
        service = new PublicCheckInService(
                checkIns,
                lookupAttempts,
                shelters,
                rateLimiter,
                5
        );
    }

    @Test
    void exactReferenceAndNormalizedPhoneReturnOnlyLookupFields() throws Exception {
        UUID reference = UUID.fromString("e5ef60c5-105b-4c74-a27c-e0f4e21cb1ea");
        UUID shelterId = UUID.fromString("410c0a9e-8e45-48b3-a983-b074d2a8c7ac");
        String expectedHash = sha256(reference + ":" + PHONE);
        CheckIn checkIn = new CheckIn(
                reference,
                expectedHash,
                point(75.0, 19.0),
                shelterId
        );
        when(checkIns.findByPhoneReferenceHash(expectedHash))
                .thenReturn(Optional.of(checkIn));
        when(rateLimiter.tryAcquire(anyString(), anyInt())).thenReturn(0L);
        when(shelters.findById(shelterId)).thenReturn(Optional.of(
                new Shelter("Community Shelter", "Address", point(75.0, 19.0), 20, 12, null)
        ));

        PublicCheckInLookupResponse response = service.lookup(
                new PublicCheckInLookupRequest(reference, null, "+1 (555) 123-4567"),
                "192.0.2.10"
        );

        assertThat(response.found()).isTrue();
        assertThat(response.shelterName()).isEqualTo("Community Shelter");
        assertThat(response.checkedInAt()).isEqualTo(checkIn.getCheckedInAt());

        JsonNode json = objectMapper.valueToTree(response);
        Set<String> fields = new java.util.HashSet<>();
        json.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder(
                "found",
                "shelter_name",
                "checked_in_at"
        );
        assertThat(json.toString()).doesNotContain(PHONE, reference.toString());

        ArgumentCaptor<PublicCheckInLookupAttempt> attempt =
                ArgumentCaptor.forClass(PublicCheckInLookupAttempt.class);
        verify(lookupAttempts).save(attempt.capture());
        assertThat(ReflectionTestUtils.getField(attempt.getValue(), "phoneHash"))
                .isEqualTo(sha256(PHONE));
        assertThat(ReflectionTestUtils.getField(attempt.getValue(), "ipHash"))
                .isEqualTo(sha256("192.0.2.10"));
    }

    @Test
    void exactNameAndPhoneReturnOnlyLookupFields() throws Exception {
        UUID reference = UUID.fromString("e5ef60c5-105b-4c74-a27c-e0f4e21cb1ea");
        String expectedHash = sha256("Asha Patil:" + PHONE);
        CheckIn checkIn = new CheckIn(
                reference,
                sha256(reference + ":" + PHONE),
                expectedHash,
                point(75.0, 19.0),
                null
        );
        when(checkIns.findFirstByNamePhoneHashOrderByCheckedInAtDesc(expectedHash))
                .thenReturn(Optional.of(checkIn));
        when(rateLimiter.tryAcquire(anyString(), anyInt())).thenReturn(0L);

        PublicCheckInLookupResponse response = service.lookup(
                new PublicCheckInLookupRequest(null, " Asha Patil ", "+1 (555) 123-4567"),
                "192.0.2.10"
        );

        assertThat(response.found()).isTrue();
        assertThat(response.checkedInAt()).isEqualTo(checkIn.getCheckedInAt());
        JsonNode json = objectMapper.valueToTree(response);
        assertThat(json.toString()).doesNotContain(PHONE, "Asha Patil", reference.toString());
        verify(checkIns).findFirstByNamePhoneHashOrderByCheckedInAtDesc(expectedHash);
        verify(checkIns, never()).findByPhoneReferenceHash(anyString());
    }

    @Test
    void nameLookupDoesNotUsePartialOrCaseInsensitiveMatching() {
        when(rateLimiter.tryAcquire(anyString(), anyInt())).thenReturn(0L);
        when(checkIns.findFirstByNamePhoneHashOrderByCheckedInAtDesc(anyString()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.lookup(
                new PublicCheckInLookupRequest(null, "asha", PHONE),
                "192.0.2.10"
        )).isInstanceOf(CheckInNotFoundException.class);
    }

    @Test
    void missingReferenceAndWrongPhoneHaveTheSamePublicError() throws Exception {
        UUID knownReference = UUID.fromString("e5ef60c5-105b-4c74-a27c-e0f4e21cb1ea");
        when(rateLimiter.tryAcquire(anyString(), anyInt())).thenReturn(0L);
        when(checkIns.findByPhoneReferenceHash(anyString()))
                .thenReturn(Optional.empty());
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new PublicCheckInController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        MvcResult wrongPhone = mvc.perform(post("/api/public/check-ins/lookup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson(knownReference, "+15550000000")))
                .andExpect(status().isNotFound())
                .andReturn();
        MvcResult missingReference = mvc.perform(post("/api/public/check-ins/lookup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson(UUID.randomUUID(), PHONE)))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode wrongBody = objectMapper.readTree(wrongPhone.getResponse().getContentAsString());
        JsonNode missingBody = objectMapper.readTree(
                missingReference.getResponse().getContentAsString()
        );
        assertThat(wrongBody.path("status").asInt())
                .isEqualTo(missingBody.path("status").asInt());
        assertThat(wrongBody.path("code").asText())
                .isEqualTo(missingBody.path("code").asText())
                .isEqualTo("CHECK_IN_NOT_FOUND");
        assertThat(wrongBody.path("message").asText())
                .isEqualTo(missingBody.path("message").asText());
        assertThat(wrongPhone.getResponse().getContentAsString())
                .doesNotContain(PHONE, "+15550000000", knownReference.toString());
    }

    @Test
    void lookupRateLimitReturnsRetryAfterAndDoesNotQueryOrLog() throws Exception {
        when(rateLimiter.tryAcquire(anyString(), anyInt())).thenReturn(37L);
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new PublicCheckInController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        MvcResult result = mvc.perform(post("/api/public/check-ins/lookup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson(UUID.randomUUID(), PHONE)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "37"))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.path("code").asText())
                .isEqualTo("CHECK_IN_LOOKUP_RATE_LIMITED");
        assertThat(result.getResponse().getContentAsString()).doesNotContain(PHONE);
        verify(checkIns, never()).findByPhoneReferenceHash(anyString());
        verify(lookupAttempts, never()).save(any(PublicCheckInLookupAttempt.class));
    }

    private String requestJson(UUID reference, String phone) {
        return "{\"reference_id\":\"" + reference
                + "\",\"phone_number\":\"" + phone + "\"}";
    }

    private Point point(double longitude, double latitude) {
        return GEOMETRY_FACTORY.createPoint(new Coordinate(longitude, latitude));
    }

    private static String sha256(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}
