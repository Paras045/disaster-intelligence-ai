package com.disasterintelligence.core.alerts;

import com.disasterintelligence.core.analytics.AnalyticsServiceClient;
import com.disasterintelligence.core.analytics.AnalyticsServiceUnavailableException;
import com.disasterintelligence.core.notifications.NotificationDeliveryException;
import com.disasterintelligence.core.notifications.NotificationService;
import com.disasterintelligence.core.river.RiverStation;
import com.disasterintelligence.core.river.RiverStationRepository;
import com.disasterintelligence.core.shelter.Shelter;
import com.disasterintelligence.core.shelter.ShelterRepository;
import com.disasterintelligence.core.sos.SosIncident;
import com.disasterintelligence.core.sos.SosIncidentRepository;
import com.disasterintelligence.core.sos.SosUrgency;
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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AlertEvaluationService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AlertEvaluationService.class);
    private static final int ALERT_TITLE_MAX_LENGTH = 200;
    private static final GeometryFactory GEOMETRY_FACTORY =
            new GeometryFactory(new PrecisionModel(), 4326);

    private final ShelterRepository shelters;
    private final SosIncidentRepository incidents;
    private final RiverStationRepository stations;
    private final AlertRepository alerts;
    private final AnalyticsServiceClient analytics;
    private final NotificationService notifications;
    private final AlertProperties properties;
    private final Clock clock;

    public AlertEvaluationService(
            ShelterRepository shelters,
            SosIncidentRepository incidents,
            RiverStationRepository stations,
            AlertRepository alerts,
            AnalyticsServiceClient analytics,
            NotificationService notifications,
            AlertProperties properties,
            Clock alertClock
    ) {
        this.shelters = shelters;
        this.incidents = incidents;
        this.stations = stations;
        this.alerts = alerts;
        this.analytics = analytics;
        this.notifications = notifications;
        this.properties = properties;
        this.clock = alertClock;
    }

    @Scheduled(fixedRateString = "${alerts.schedule-interval-ms:600000}")
    public void evaluateOnSchedule() {
        evaluateNow();
    }

    public void evaluateNow() {
        Instant now = clock.instant();
        evaluateShelterInventory(now);
        evaluateCriticalIncidents(now);
        evaluateStationForecasts(now);
    }

    private void evaluateShelterInventory(Instant now) {
        Map<String, Boolean> knownConditions = new HashMap<>();
        for (Shelter shelter : shelters.findAll()) {
            evaluateStock(
                    shelter,
                    AlertType.SHELTER_FOOD_PACKETS_LOW,
                    "food packets",
                    shelter.getFoodPacketsCurrent(),
                    shelter.getFoodPacketsCapacity(),
                    now,
                    knownConditions
            );
            evaluateStock(
                    shelter,
                    AlertType.SHELTER_MEDICAL_KITS_LOW,
                    "medical kits",
                    shelter.getMedicalKitsCurrent(),
                    shelter.getMedicalKitsCapacity(),
                    now,
                    knownConditions
            );
        }
        clearResolvedAlerts(
                AlertType.SHELTER_FOOD_PACKETS_LOW,
                knownConditions
        );
        clearResolvedAlerts(
                AlertType.SHELTER_MEDICAL_KITS_LOW,
                knownConditions
        );
    }

    private void evaluateStock(
            Shelter shelter,
            AlertType type,
            String itemName,
            Integer current,
            Integer capacity,
            Instant now,
            Map<String, Boolean> knownConditions
    ) {
        if (current == null || capacity == null || capacity <= 0) {
            return;
        }

        String key = type.name() + ":" + shelter.getId();
        boolean low = current / (double) capacity < properties.lowStockThreshold();
        knownConditions.put(key, low);
        if (!low) {
            return;
        }

        double remainingPercent = current * 100.0 / capacity;
        createAlert(
                type,
                key,
                "Low " + itemName + " at " + shelter.getName(),
                String.format(
                        java.util.Locale.ROOT,
                        "%s stock is %.1f%% (%d of %d), below the configured %.1f%% threshold.",
                        capitalize(itemName),
                        remainingPercent,
                        current,
                        capacity,
                        properties.lowStockThreshold() * 100.0
                ),
                "WARNING",
                shelter.getLocation(),
                now
        );
    }

    private void evaluateCriticalIncidents(Instant now) {
        Instant cutoff = now.minus(properties.criticalUnacknowledgedAfter());
        Set<String> overdueKeys = new HashSet<>();
        for (SosIncident incident : incidents.findByStatusAndUrgencyAndCreatedAtBefore(
                "SOS_RECEIVED",
                SosUrgency.CRITICAL,
                cutoff
        )) {
            String key = AlertType.CRITICAL_INCIDENT_UNACKNOWLEDGED.name()
                    + ":" + incident.getId();
            overdueKeys.add(key);
            createAlert(
                    AlertType.CRITICAL_INCIDENT_UNACKNOWLEDGED,
                    key,
                    "Critical SOS incident awaits acknowledgment",
                    "A CRITICAL SOS incident has remained in SOS_RECEIVED beyond "
                            + properties.criticalUnacknowledgedAfter().toMinutes()
                            + " minutes.",
                    "CRITICAL",
                    incident.getLocation(),
                    now
            );
        }
        clearAlertsNotInKeys(AlertType.CRITICAL_INCIDENT_UNACKNOWLEDGED, overdueKeys);
    }

    private void evaluateStationForecasts(Instant now) {
        LocalDate tomorrow = LocalDate.ofInstant(now, ZoneOffset.UTC).plusDays(1);
        Set<UUID> evaluatedStationIds = new HashSet<>();
        Set<String> highRiskKeys = new HashSet<>();

        for (RiverStation station : stations.findAll()) {
            JsonNode response;
            try {
                response = analytics.post(
                        "/predict/stations/{stationName}",
                        station.getName()
                );
            } catch (AnalyticsServiceUnavailableException exception) {
                LOGGER.warn(
                        "Could not evaluate tomorrow's forecast for station {}",
                        station.getName(),
                        exception
                );
                continue;
            }
            if (response == null) {
                LOGGER.warn(
                        "Analytics returned an empty forecast response for station {}",
                        station.getName()
                );
                continue;
            }

            String riskLevel = riskLevelFor(response, tomorrow);
            if (riskLevel == null) {
                continue;
            }

            evaluatedStationIds.add(station.getId());
            if ("HIGH".equals(riskLevel)) {
                String key = AlertType.HIGH_FLOW_ADVISORY.name()
                        + ":" + station.getId() + ":" + tomorrow;
                highRiskKeys.add(key);
                createAlert(
                        AlertType.HIGH_FLOW_ADVISORY,
                        key,
                        "model-based advisory: high-flow indicator at " + station.getName(),
                        "The high-flow indicator for the discharge forecast on " + tomorrow
                                + " is HIGH. This is a model-based advisory, "
                                + "not a flood prediction.",
                        "HIGH",
                        station.getLocation(),
                        now
                );
            }
        }

        clearStationForecastAlerts(evaluatedStationIds, highRiskKeys);
    }

    private String riskLevelFor(JsonNode response, LocalDate tomorrow) {
        JsonNode forecasts = response.path("forecasts");
        if (!forecasts.isArray()) {
            return null;
        }
        for (JsonNode forecast : forecasts) {
            if (!tomorrow.toString().equals(forecast.path("forecast_date").asText())) {
                continue;
            }
            String riskLevel = forecast.path("risk_level").asText();
            if ("NORMAL".equals(riskLevel)
                    || "ELEVATED".equals(riskLevel)
                    || "HIGH".equals(riskLevel)) {
                return riskLevel;
            }
        }
        return null;
    }

    private void clearResolvedAlerts(AlertType type, Map<String, Boolean> knownConditions) {
        for (Alert alert : alerts.findByAlertTypeAndStatus(type.name(), Alert.ACTIVE)) {
            if (Boolean.FALSE.equals(knownConditions.get(alert.getDedupeKey()))) {
                alert.clear();
                alerts.save(alert);
            }
        }
    }

    private void clearAlertsNotInKeys(AlertType type, Set<String> activeKeys) {
        for (Alert alert : alerts.findByAlertTypeAndStatus(type.name(), Alert.ACTIVE)) {
            if (!activeKeys.contains(alert.getDedupeKey())) {
                alert.clear();
                alerts.save(alert);
            }
        }
    }

    private void clearStationForecastAlerts(
            Set<UUID> evaluatedStationIds,
            Set<String> highRiskKeys
    ) {
        for (Alert alert : alerts.findByAlertTypeAndStatus(
                AlertType.HIGH_FLOW_ADVISORY.name(),
                Alert.ACTIVE
        )) {
            if (alert.getDedupeKey() == null) {
                continue;
            }
            for (UUID stationId : evaluatedStationIds) {
                String prefix = AlertType.HIGH_FLOW_ADVISORY.name() + ":" + stationId + ":";
                if (alert.getDedupeKey().startsWith(prefix)
                        && !highRiskKeys.contains(alert.getDedupeKey())) {
                    alert.clear();
                    alerts.save(alert);
                    break;
                }
            }
        }
    }

    private void createAlert(
            AlertType type,
            String key,
            String title,
            String description,
            String severity,
            Point location,
            Instant issuedAt
    ) {
        String boundedTitle = title.length() <= ALERT_TITLE_MAX_LENGTH
                ? title
                : title.substring(0, ALERT_TITLE_MAX_LENGTH);
        Alert alert = new Alert(
                type,
                key,
                boundedTitle,
                description,
                severity,
                location,
                issuedAt
        );
        int inserted = alerts.insertActiveIfAbsent(
                alert.getId(),
                boundedTitle,
                description,
                severity,
                location.getX(),
                location.getY(),
                issuedAt,
                type.name(),
                key
        );
        if (inserted == 1) {
            try {
                notifications.send(alert);
            } catch (NotificationDeliveryException exception) {
                LOGGER.error(
                        "Alert {} was persisted, but notification delivery failed",
                        key,
                        exception
                );
            }
        }
    }

    private String capitalize(String value) {
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
}
