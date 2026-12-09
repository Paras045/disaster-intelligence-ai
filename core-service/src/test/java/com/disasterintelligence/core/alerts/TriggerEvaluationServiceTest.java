package com.disasterintelligence.core.alerts;

import com.disasterintelligence.core.analytics.AnalyticsServiceClient;
import com.disasterintelligence.core.notifications.NotificationService;
import com.disasterintelligence.core.river.RiverStation;
import com.disasterintelligence.core.river.RiverStationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TriggerEvaluationServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-01T12:00:00Z");
    private static final GeometryFactory GEOMETRY_FACTORY =
            new GeometryFactory(new PrecisionModel(), 4326);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private RiverStationRepository stations;
    @Mock
    private AnalyticsServiceClient analytics;
    @Mock
    private TriggerHistoryRepository history;
    @Mock
    private AlertRepository alerts;
    @Mock
    private NotificationService notifications;

    private TriggerEvaluationService service;
    private final List<TriggerHistory> savedHistory = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        service = new TriggerEvaluationService(
                stations,
                analytics,
                history,
                alerts,
                notifications,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        RiverStation station = org.mockito.Mockito.mock(RiverStation.class);
        when(station.getName()).thenReturn("Station A");
        when(station.getLocation()).thenReturn(point(75.0, 19.0));
        when(stations.findAll()).thenReturn(List.of(station));
        when(alerts.insertActiveIfAbsent(
                any(),
                anyString(),
                anyString(),
                anyString(),
                anyDouble(),
                anyDouble(),
                any(),
                anyString(),
                anyString()
        )).thenReturn(1);
        when(alerts.findByDedupeKeyAndStatus(anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(history.findFirstBySubjectTypeAndSubjectIdAndHazardAndTriggerLevelNotOrderByComputedAtDesc(
                anyString(),
                anyString(),
                anyString(),
                anyString()
        )).thenAnswer(invocation -> {
            String subjectType = invocation.getArgument(0);
            String subjectId = invocation.getArgument(1);
            String hazard = invocation.getArgument(2);
            String excludedLevel = invocation.getArgument(3);
            return savedHistory.stream()
                    .filter(item -> !item.getTriggerLevel().equals(excludedLevel))
                    .filter(item -> item.subjectMatches(subjectType, subjectId, hazard))
                    .max(Comparator.comparing(TriggerHistory::getComputedAt));
        });
        when(history.save(any(TriggerHistory.class))).thenAnswer(invocation -> {
            TriggerHistory entry = invocation.getArgument(0);
            savedHistory.add(entry);
            return entry;
        });
        when(analytics.get("/api/triggers/drought/districts"))
                .thenReturn(OBJECT_MAPPER.readTree("{\"districts\":[]}"));
        when(analytics.get(
                "/api/triggers/drought/stations/{name}",
                "Station A"
        )).thenReturn(trigger("INSUFFICIENT_DATA"));
    }

    @Test
    void unchangedTriggerCreatesOneAlertAndNoRepeatedNotifications() throws Exception {
        JsonNode trigger = trigger("TRIGGER_1");
        when(analytics.get(
                "/api/triggers/flood/stations/{name}",
                "Station A"
        )).thenReturn(trigger);

        service.evaluateNow();
        service.evaluateNow();

        verify(alerts, times(1)).insertActiveIfAbsent(
                any(),
                anyString(),
                anyString(),
                anyString(),
                anyDouble(),
                anyDouble(),
                any(),
                anyString(),
                anyString()
        );
        verify(notifications, org.mockito.Mockito.never()).send(any(Alert.class));
        assertThat(savedHistory)
                .filteredOn(item -> item.getHazard().equals("FLOOD"))
                .hasSize(2);
    }

    @Test
    void triggerTwoSendsNotificationOnlyWhenLevelChanges() throws Exception {
        AtomicReference<JsonNode> current = new AtomicReference<>(trigger("TRIGGER_2"));
        when(analytics.get(
                "/api/triggers/flood/stations/{name}",
                "Station A"
        )).thenAnswer(invocation -> current.get());

        service.evaluateNow();
        service.evaluateNow();

        current.set(trigger("TRIGGER_3"));
        service.evaluateNow();

        verify(notifications, times(2)).send(any(Alert.class));
        verify(alerts, times(2)).insertActiveIfAbsent(
                any(),
                anyString(),
                anyString(),
                anyString(),
                anyDouble(),
                anyDouble(),
                any(),
                anyString(),
                anyString()
        );
    }

    private static JsonNode trigger(String level) throws Exception {
        return OBJECT_MAPPER.readTree("""
                {
                  "trigger_level": "%s",
                  "label": "high-flow trigger, model-based advisory, not a flood warning",
                  "reason_values": [{"name": "forecast_discharge_m3s", "value": 121.0}],
                  "computed_at": "2026-07-01T12:00:00Z"
                }
                """.formatted(level));
    }

    private Point point(double longitude, double latitude) {
        return GEOMETRY_FACTORY.createPoint(new Coordinate(longitude, latitude));
    }
}
