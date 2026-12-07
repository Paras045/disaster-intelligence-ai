package com.disasterintelligence.core.shelter;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record ShelterRequest(
        @NotBlank @Size(max = 200) String name,
        @NotBlank String address,
        @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") BigDecimal latitude,
        @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") BigDecimal longitude,
        @NotNull @Min(0) Integer capacity,
        @NotNull @Min(0) Integer availableBeds,
        UUID managerId,
        @Min(0) Integer foodPacketsCurrent,
        @Min(0) Integer foodPacketsCapacity,
        @Min(0) Integer medicalKitsCurrent,
        @Min(0) Integer medicalKitsCapacity
) {
    @AssertTrue(message = "foodPacketsCurrent must not exceed foodPacketsCapacity")
    @JsonIgnore
    public boolean isFoodPacketsWithinCapacity() {
        return foodPacketsCurrent == null
                || foodPacketsCapacity == null
                || foodPacketsCurrent <= foodPacketsCapacity;
    }

    @AssertTrue(message = "medicalKitsCurrent must not exceed medicalKitsCapacity")
    @JsonIgnore
    public boolean isMedicalKitsWithinCapacity() {
        return medicalKitsCurrent == null
                || medicalKitsCapacity == null
                || medicalKitsCurrent <= medicalKitsCapacity;
    }
}
