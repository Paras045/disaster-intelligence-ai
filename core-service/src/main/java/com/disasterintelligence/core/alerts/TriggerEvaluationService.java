package com.disasterintelligence.core.alerts;

import com.disasterintelligence.core.analytics.AnalyticsServiceClient;
import com.disasterintelligence.core.analytics.AnalyticsServiceUnavailableException;
import com.disasterintelligence.core.notifications.NotificationDeliveryException;
import com.disasterintelligence.core.notifications.NotificationService;
import com.disasterintelligence.core.river.RiverStation;
import com.disasterintelligence.core.river.RiverStationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;

@Service
public class TriggerEvaluationService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(TriggerEvaluationService.class);
    private static final GeometryFactory GEOMETRY_FACTORY =
            new GeometryFactory(new PrecisionModel(), 4326);
    private static final String INSUFFICIENT_DATA = "INSUFFICIENT_DATA";

    private final RiverStationRepository stations;
    private final AnalyticsServiceClient analytics;
    private final TriggerHistoryRepository history;
    private final AlertRepository alerts;
    private final NotificationService notifications;
    private final Clock clock;

    public TriggerEvaluationService(
            RiverStationRepository stations,
            AnalyticsServiceClient analytics,
            TriggerHistoryRepository history,
            AlertRepository alerts,
            NotificationService notifications,
            Clock alertClock
    ) {
        this.stations = stations;
        this.analytics = analytics;
        this.history = history;
        this.alerts = alerts;
        this.notifications = notifications;
        this.clock = alertClock;
    }

    @Scheduled(fixedRateString = "${alerts.schedule-interval-ms:600000}")
    public void evaluateOnSchedule() {
        evaluateNow();
    }

    public void evaluateNow() {
        for (RiverStation station : stations.findAll()) {
            evaluateStation(station, "FLOOD", "/api/triggers/flood/stations/{name}");
            evaluateStation(station, "DROUGHT", "/api/triggers/drought/stations/{name}");
        }
        evaluateDistricts();
    }

    private void evaluateStation(
            RiverStation station,
            String hazard,
            String endpoint
    ) {
        JsonNode response;
        try {
            response = analytics.get(endpoint, station.getName());
        } catch (AnalyticsServiceUnavailableException exception) {
            LOGGER.warn(
                    "Could not evaluate {} trigger for station {}",
                    hazard,
                    station.getName(),
                    exception
            );
            return;
        }
        evaluate(
                "STATION",
                station.getName(),
                hazard,
                response,
                station.getLocation()
        );
    }

    private void evaluateDistricts() {
        JsonNode response;
        try {
            response = analytics.get("/api/triggers/drought/districts");
        } catch (AnalyticsServiceUnavailableException exception) {
            LOGGER.warn("Could not evaluate district drought triggers", exception);
            return;
        }
        JsonNode districts = response.path("districts");
        if (!districts.isArray()) {
            LOGGER.warn("Analytics returned no district drought trigger array");
            return;
        }
        for (JsonNode district : districts) {
            String shapeId = district.path("shape_id").asText(null);
            JsonNode centroid = district.path("centroid");
            if (shapeId == null || !centroid.isObject()
                    || !centroid.path("longitude").isNumber()
                    || !centroid.path("latitude").isNumber()) {
                LOGGER.warn("Skipping district trigger without stable ID and centroid");
                continue;
            }
            Point location = GEOMETRY_FACTORY.createPoint(new Coordinate(
                    centroid.path("longitude").asDouble(),
                    centroid.path("latitude").asDouble()
            ));
            evaluate("AREA", shapeId, "DROUGHT", district, location);
        }
    }

    private void evaluate(
            String subjectType,
            String subjectId,
            String hazard,
            JsonNode response,
            Point location
    ) {
        if (response == null || response.isNull()) {
            LOGGER.warn("Analytics returned an empty {} trigger for {}", hazard, subjectId);
            return;
        }
        String level = response.path("trigger_level").asText(null);
        JsonNode reasonValues = response.path("reason_values");
        String computedAtValue = response.path("computed_at").asText(null);
        if (level == null || !reasonValues.isArray() || computedAtValue == null
                || !isRecognizedLevel(level)) {
            LOGGER.warn(
                    "Skipping malformed {} trigger response for {}",
                    hazard,
                    subjectId
            );
            return;
        }
        Instant computedAt;
        try {
            computedAt = Instant.parse(computedAtValue);
        } catch (DateTimeParseException exception) {
            LOGGER.warn(
                    "Skipping {} trigger with invalid computed_at for {}",
                    hazard,
                    subjectId,
                    exception
            );
            return;
        }

        String previous = history
                .findFirstBySubjectTypeAndSubjectIdAndHazardAndTriggerLevelNotOrderByComputedAtDesc(
                        subjectType,
                        subjectId,
                        hazard,
                        INSUFFICIENT_DATA
                )
                .map(TriggerHistory::getTriggerLevel)
                .orElse("NONE");
        history.save(new TriggerHistory(
                subjectType,
                subjectId,
                hazard,
                level,
                reasonValues,
                computedAt
        ));
        if (INSUFFICIENT_DATA.equals(level)) {
            return;
        }
        if (previous.equals(level)) {
            return;
        }

        Instant alertIssuedAt = clock.instant();
        AlertType alertType = "FLOOD".equals(hazard)
                ? AlertType.FLOOD_TRIGGER
                : AlertType.DROUGHT_TRIGGER;
        String previousKey = dedupeKey(subjectType, subjectId, hazard, previous);
        String currentKey = dedupeKey(subjectType, subjectId, hazard, level);
        Alert activeAlert = alerts.findByDedupeKeyAndStatus(
                previousKey,
                Alert.ACTIVE
        ).orElse(null);

        if (levelNumber(level) > levelNumber(previous)) {
            if (activeAlert != null) {
                activeAlert.clear();
                alerts.save(activeAlert);
            }
            createAlert(
                    alertType,
                    currentKey,
                    subjectId,
                    hazard,
                    level,
                    response,
                    reasonValues,
                    location,
                    alertIssuedAt
            );
            return;
        }

        if ("NONE".equals(level)) {
            if (activeAlert != null) {
                activeAlert.clear();
                alerts.save(activeAlert);
            }
            return;
        }

        if (activeAlert != null) {
            activeAlert.updateTrigger(
                    currentKey,
                    alertTitle(subjectId, hazard, level),
                    alertDescription(response, reasonValues),
                    severity(level)
            );
            alerts.save(activeAlert);
        } else {
            createAlert(
                    alertType,
                    currentKey,
                    subjectId,
                    hazard,
                    level,
                    response,
                    reasonValues,
                    location,
                    alertIssuedAt
            );
        }
    }

    private void createAlert(
            AlertType alertType,
            String key,
            String subjectId,
            String hazard,
            String level,
            JsonNode response,
            JsonNode reasonValues,
            Point location,
            Instant issuedAt
    ) {
        String title = boundedTitle(alertTitle(subjectId, hazard, level));
        String description = alertDescription(response, reasonValues);
        Alert alert = new Alert(
                alertType,
                key,
                title,
                description,
                severity(level),
                location,
                issuedAt
        );
        int inserted = alerts.insertActiveIfAbsent(
                alert.getId(),
                title,
                description,
                severity(level),
                location.getX(),
                location.getY(),
                issuedAt,
                alertType.name(),
                key
        );
        if (inserted == 1 && levelNumber(level) >= 2) {
            try {
                notifications.send(alert);
            } catch (NotificationDeliveryException exception) {
                LOGGER.error(
                        "{} trigger alert persisted but notification delivery failed",
                        key,
                        exception
                );
            }
        }
    }

    private String alertTitle(String subjectId, String hazard, String level) {
        return "DROUGHT".equals(hazard)
                ? "Drought trigger " + level + " at " + subjectId
                : "High-flow trigger " + level + " at " + subjectId;
    }

    private String boundedTitle(String title) {
        return title.length() <= 200 ? title : title.substring(0, 200);
    }

    private String alertDescription(JsonNode response, JsonNode reasonValues) {
        String label = response.path("label").asText();
        return label + ". Trigger reason values: " + reasonValues;
    }

    private String dedupeKey(
            String subjectType,
            String subjectId,
            String hazard,
            String level
    ) {
        return "TRIGGER:" + hazard + ":" + subjectType + ":" + subjectId + ":" + level;
    }

    private String severity(String level) {
        return switch (level) {
            case "TRIGGER_1" -> "WARNING";
            case "TRIGGER_2" -> "HIGH";
            case "TRIGGER_3" -> "CRITICAL";
            default -> throw new IllegalArgumentException("Unsupported trigger level");
        };
    }

    private boolean isRecognizedLevel(String level) {
        return "NONE".equals(level)
                || INSUFFICIENT_DATA.equals(level)
                || "TRIGGER_1".equals(level)
                || "TRIGGER_2".equals(level)
                || "TRIGGER_3".equals(level);
    }

    private int levelNumber(String level) {
        return switch (level) {
            case "NONE" -> 0;
            case "TRIGGER_1" -> 1;
            case "TRIGGER_2" -> 2;
            case "TRIGGER_3" -> 3;
            default -> throw new IllegalArgumentException("Unsupported trigger level");
        };
    }
}
