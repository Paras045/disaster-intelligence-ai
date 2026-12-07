package com.disasterintelligence.core.analytics;

import com.disasterintelligence.core.river.NearestRiverStation;
import com.disasterintelligence.core.river.RiverStationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Service
public class AnalyticsSnapshotService {

    private final RiverStationRepository stations;
    private final AnalyticsServiceClient analytics;
    private final ObjectMapper objectMapper;

    public AnalyticsSnapshotService(
            RiverStationRepository stations,
            AnalyticsServiceClient analytics,
            ObjectMapper objectMapper
    ) {
        this.stations = stations;
        this.analytics = analytics;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> capture(Point incidentLocation) {
        Instant capturedAt = Instant.now();
        Optional<NearestRiverStation> nearest = stations.findNearest(
                incidentLocation.getX(),
                incidentLocation.getY()
        );
        if (nearest.isEmpty()) {
            return Map.of(
                    "status", "NO_STATION",
                    "captured_at", capturedAt.toString(),
                    "error", "No river station is available for this location"
            );
        }

        NearestRiverStation station = nearest.get();
        String livePath = "/live/stations/{stationName}";
        String predictionPath = "/predict/stations/{stationName}";
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("status", "AVAILABLE");
        snapshot.put("station_id", station.getStationId().toString());
        snapshot.put("station_name", station.getStationName());
        snapshot.put("distance_km", station.getDistanceMeters() / 1000.0);
        snapshot.put("captured_at", capturedAt.toString());

        Map<String, Object> data = new LinkedHashMap<>();
        Map<String, String> errors = new LinkedHashMap<>();
        fetchAnalytics(
                () -> analytics.get(livePath, station.getStationName()),
                "latest_observation",
                data,
                errors
        );
        fetchAnalytics(
                () -> analytics.post(predictionPath, station.getStationName()),
                "prediction",
                data,
                errors
        );
        snapshot.putAll(data);
        if (!errors.isEmpty()) {
            snapshot.put("status", data.isEmpty() ? "UNAVAILABLE" : "PARTIAL");
            snapshot.put("errors", errors);
        }
        return snapshot;
    }

    private void fetchAnalytics(
            AnalyticsRequest request,
            String resultKey,
            Map<String, Object> data,
            Map<String, String> errors
    ) {
        try {
            JsonNode result = request.fetch();
            if (result == null) {
                errors.put(resultKey, "Analytics service returned an empty response");
            } else {
                data.put(resultKey, objectMapper.convertValue(result, Object.class));
            }
        } catch (AnalyticsServiceUnavailableException exception) {
            errors.put(resultKey, "Analytics service is temporarily unavailable");
        }
    }

    @FunctionalInterface
    private interface AnalyticsRequest {
        JsonNode fetch();
    }
}
