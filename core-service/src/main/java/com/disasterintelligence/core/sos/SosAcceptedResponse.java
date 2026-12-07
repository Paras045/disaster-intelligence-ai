package com.disasterintelligence.core.sos;

import java.util.UUID;

public record SosAcceptedResponse(UUID reportId, String status) {
}
