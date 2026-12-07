package com.disasterintelligence.core.sos;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping({"/sos/incidents", "/api/sos/incidents"})
public class SosIncidentController {

    private final SosIncidentService incidents;

    public SosIncidentController(SosIncidentService incidents) {
        this.incidents = incidents;
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('COMMAND_ADMIN', 'RESCUE_TEAM')")
    public SosIncidentResponse getIncident(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return incidents.getIncident(id, jwt.getSubject());
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('COMMAND_ADMIN', 'RESCUE_TEAM')")
    public SosIncidentResponse transition(
            @PathVariable UUID id,
            @Valid @RequestBody SosStatusUpdateRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return incidents.transition(id, request, jwt.getSubject());
    }

    @PatchMapping("/{id}/urgency")
    @PreAuthorize("hasRole('COMMAND_ADMIN')")
    public SosIncidentResponse changeUrgency(
            @PathVariable UUID id,
            @Valid @RequestBody SosUrgencyUpdateRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return incidents.changeUrgency(id, request, jwt.getSubject());
    }
}
