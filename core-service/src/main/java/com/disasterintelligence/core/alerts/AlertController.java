package com.disasterintelligence.core.alerts;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/alerts")
public class AlertController {

    private final AlertRepository alerts;

    public AlertController(AlertRepository alerts) {
        this.alerts = alerts;
    }

    @GetMapping
    public List<AlertResponse> activeAlerts() {
        return alerts.findByStatusOrderByIssuedAtDesc(Alert.ACTIVE)
                .stream()
                .map(AlertResponse::from)
                .toList();
    }
}
