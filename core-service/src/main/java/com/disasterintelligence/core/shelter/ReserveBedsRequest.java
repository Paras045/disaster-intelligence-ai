package com.disasterintelligence.core.shelter;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ReserveBedsRequest(
        @NotNull @Min(1) Integer count
) {
}
