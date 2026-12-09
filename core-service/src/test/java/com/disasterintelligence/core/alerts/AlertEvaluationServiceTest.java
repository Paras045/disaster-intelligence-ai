package com.disasterintelligence.core.alerts;

import com.disasterintelligence.core.notifications.NotificationService;
import com.disasterintelligence.core.shelter.Shelter;
import com.disasterintelligence.core.shelter.ShelterRepository;
import com.disasterintelligence.core.sos.SosCategory;
import com.disasterintelligence.core.sos.SosIncident;
import com.disasterintelligence.core.sos.SosIncidentRepository;
import com.disasterintelligence.core.sos.SosUrgency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlertEvaluationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final GeometryFactory GEOMETRY_FACTORY =
            new GeometryFactory(new PrecisionModel(), 4326);

    @Mock
    private ShelterRepository shelters;
    @Mock
    private SosIncidentRepository incidents;
    @Mock
    private AlertRepository alerts;
    @Mock
    private NotificationService notifications;

    private AlertEvaluationService service;

    @BeforeEach
    void setUp() {
        service = new AlertEvaluationService(
                shelters,
                incidents,
                alerts,
                notifications,
                new AlertProperties(0.15, Duration.ofMinutes(15)),
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        when(alerts.findByAlertTypeAndStatus(anyString(), anyString()))
                .thenReturn(List.of());
    }

    @Test
    void usesFixedClockAndDoesNotNotifyTwiceForTheSameActiveAlerts() {
        Shelter shelter = shelter(14, 100, 15, 100);
        SosIncident incident = new SosIncident(
                null,
                SosCategory.MEDICAL,
                "Assistance needed",
                point(-0.2, 51.5),
                1,
                SosUrgency.CRITICAL
        );
        when(shelters.findAll()).thenReturn(List.of(shelter));
        when(incidents.findByStatusAndUrgencyAndCreatedAtBefore(
                "SOS_RECEIVED",
                SosUrgency.CRITICAL,
                NOW.minus(Duration.ofMinutes(15))
        )).thenReturn(List.of(incident));
        Set<String> insertedKeys = new HashSet<>();
        List<String> attemptedKeys = new ArrayList<>();
        when(alerts.insertActiveIfAbsent(
                any(UUID.class),
                anyString(),
                anyString(),
                anyString(),
                anyDouble(),
                anyDouble(),
                any(Instant.class),
                anyString(),
                anyString()
        )).thenAnswer(invocation -> {
            String key = invocation.getArgument(8);
            attemptedKeys.add(key);
            return insertedKeys.add(key) ? 1 : 0;
        });

        service.evaluateNow();
        service.evaluateNow();

        assertThat(attemptedKeys).hasSize(4);
        assertThat(attemptedKeys.subList(0, 2))
                .containsExactlyElementsOf(attemptedKeys.subList(2, 4));
        verify(notifications, times(2)).send(any(Alert.class));
        verify(incidents, times(2)).findByStatusAndUrgencyAndCreatedAtBefore(
                "SOS_RECEIVED",
                SosUrgency.CRITICAL,
                NOW.minus(Duration.ofMinutes(15))
        );

    }

    @Test
    void clearsLowStockAlertWhenKnownStockRecovers() {
        Shelter shelter = shelter(20, 100, null, null);
        String key = AlertType.SHELTER_FOOD_PACKETS_LOW.name() + ":" + shelter.getId();
        Alert existing = new Alert(
                AlertType.SHELTER_FOOD_PACKETS_LOW,
                key,
                "Low food packets",
                "Below threshold",
                "WARNING",
                shelter.getLocation(),
                NOW.minus(Duration.ofMinutes(10))
        );
        when(shelters.findAll()).thenReturn(List.of(shelter));
        when(incidents.findByStatusAndUrgencyAndCreatedAtBefore(
                "SOS_RECEIVED",
                SosUrgency.CRITICAL,
                NOW.minus(Duration.ofMinutes(15))
        )).thenReturn(List.of());
        when(alerts.findByAlertTypeAndStatus(
                AlertType.SHELTER_FOOD_PACKETS_LOW.name(),
                Alert.ACTIVE
        )).thenReturn(List.of(existing));

        service.evaluateNow();

        assertThat(existing.getStatus()).isEqualTo(Alert.CLEARED);
        verify(alerts).save(existing);
    }

    @Test
    void skipsInventoryWhenCurrentOrCapacityIsMissing() {
        when(shelters.findAll()).thenReturn(List.of(
                shelter(null, 100, 1, null),
                shelter(0, null, null, 10),
                shelter(0, 0, 0, 0)
        ));
        when(incidents.findByStatusAndUrgencyAndCreatedAtBefore(
                "SOS_RECEIVED",
                SosUrgency.CRITICAL,
                NOW.minus(Duration.ofMinutes(15))
        )).thenReturn(List.of());
        service.evaluateNow();

        verify(alerts, org.mockito.Mockito.never()).insertActiveIfAbsent(
                any(UUID.class),
                anyString(),
                anyString(),
                anyString(),
                anyDouble(),
                anyDouble(),
                any(Instant.class),
                anyString(),
                anyString()
        );
    }

    private Shelter shelter(
            Integer foodCurrent,
            Integer foodCapacity,
            Integer medicalCurrent,
            Integer medicalCapacity
    ) {
        return new Shelter(
                "Test shelter",
                "Test address",
                point(-0.1, 51.5),
                10,
                10,
                null,
                foodCurrent,
                foodCapacity,
                medicalCurrent,
                medicalCapacity
        );
    }

    private Point point(double longitude, double latitude) {
        return GEOMETRY_FACTORY.createPoint(new Coordinate(longitude, latitude));
    }
}
