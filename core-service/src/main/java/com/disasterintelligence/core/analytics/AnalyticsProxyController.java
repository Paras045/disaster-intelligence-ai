package com.disasterintelligence.core.analytics;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsProxyController {

    private final AnalyticsServiceClient analytics;

    public AnalyticsProxyController(AnalyticsServiceClient analytics) {
        this.analytics = analytics;
    }

    @GetMapping("/summary")
    public JsonNode summary() {
        return analytics.get("/api/summary");
    }

    @GetMapping("/discharge/recent")
    public JsonNode recentDischarge(@RequestParam(defaultValue = "20") int limit) {
        return analytics.get("/api/discharge/recent?limit=" + limit);
    }

    @GetMapping("/rainfall/summary")
    public JsonNode rainfallSummary() {
        return analytics.get("/api/rainfall/summary");
    }

    @GetMapping("/rainfall/monthly")
    public JsonNode monthlyRainfall() {
        return analytics.get("/api/rainfall/monthly");
    }

    @GetMapping("/rainfall/daily")
    public JsonNode dailyRainfall() {
        return analytics.get("/api/rainfall/daily");
    }

    @GetMapping("/stations")
    public JsonNode stations() {
        return analytics.get("/api/stations");
    }

    @GetMapping("/stations/{stationName}")
    public JsonNode stationHistory(@PathVariable String stationName) {
        return analytics.get("/api/stations/{stationName}", stationName);
    }

    @GetMapping("/live/stations/{stationName}")
    public JsonNode liveStation(@PathVariable String stationName) {
        return analytics.get("/live/stations/{stationName}", stationName);
    }

    @PostMapping("/predict/stations/{stationName}")
    public JsonNode predictStation(@PathVariable String stationName) {
        return analytics.post("/predict/stations/{stationName}", stationName);
    }

    @GetMapping("/triggers/flood/stations/{stationName}")
    public JsonNode floodStationTrigger(@PathVariable String stationName) {
        return analytics.get("/api/triggers/flood/stations/{stationName}", stationName);
    }

    @GetMapping("/triggers/drought/stations/{stationName}")
    public JsonNode droughtStationTrigger(@PathVariable String stationName) {
        return analytics.get("/api/triggers/drought/stations/{stationName}", stationName);
    }

    @GetMapping("/triggers/drought/districts")
    public JsonNode droughtDistrictTriggers() {
        return analytics.get("/api/triggers/drought/districts");
    }

    @GetMapping("/districts")
    public JsonNode districts() {
        return analytics.get("/api/districts");
    }
}
