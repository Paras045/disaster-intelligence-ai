package com.disasterintelligence.core.shelter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@Validated
@RestController
@RequestMapping("/api/shelters")
public class ShelterController {

    private final ShelterService shelters;

    public ShelterController(ShelterService shelters) {
        this.shelters = shelters;
    }

    @GetMapping("/nearby")
    public List<NearbyShelterResponse> nearbyWithOpenBeds(
            @RequestParam @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
            @RequestParam @DecimalMin("-180.0") @DecimalMax("180.0") double longitude,
            @RequestParam(defaultValue = "5000") @Positive double radiusMeters
    ) {
        return shelters.findNearbyWithOpenBeds(latitude, longitude, radiusMeters);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SHELTER_MANAGER', 'COMMAND_ADMIN')")
    public List<ShelterResponse> findAll() {
        return shelters.findAll();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SHELTER_MANAGER', 'COMMAND_ADMIN')")
    public ShelterResponse findById(@PathVariable UUID id) {
        return shelters.findById(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SHELTER_MANAGER', 'COMMAND_ADMIN')")
    public ResponseEntity<ShelterResponse> create(@Valid @RequestBody ShelterRequest request) {
        ShelterResponse created = shelters.create(request);
        return ResponseEntity.created(URI.create("/api/shelters/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SHELTER_MANAGER', 'COMMAND_ADMIN')")
    public ShelterResponse update(
            @PathVariable UUID id,
            @Valid @RequestBody ShelterRequest request
    ) {
        return shelters.update(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SHELTER_MANAGER', 'COMMAND_ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        shelters.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/reserve-beds")
    @PreAuthorize("hasAnyRole('SHELTER_MANAGER', 'COMMAND_ADMIN')")
    public ResponseEntity<ShelterResponse> reserveBeds(
            @PathVariable UUID id,
            @Valid @RequestBody ReserveBedsRequest request
    ) {
        return ResponseEntity.status(HttpStatus.OK)
                .body(shelters.reserveBeds(id, request.count()));
    }
}
