package com.disasterintelligence.core.analytics;

import com.fasterxml.jackson.databind.JsonNode;

public interface AnalyticsServiceClient {
    JsonNode get(String path, Object... uriVariables);

    JsonNode post(String path, Object... uriVariables);
}
