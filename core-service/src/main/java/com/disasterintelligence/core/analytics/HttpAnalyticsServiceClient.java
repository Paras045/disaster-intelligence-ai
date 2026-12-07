package com.disasterintelligence.core.analytics;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpAnalyticsServiceClient implements AnalyticsServiceClient {

    private final RestClient restClient;

    public HttpAnalyticsServiceClient(RestClient analyticsRestClient) {
        this.restClient = analyticsRestClient;
    }

    @Override
    public JsonNode get(String path, Object... uriVariables) {
        try {
            return restClient.get()
                    .uri(path, uriVariables)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException exception) {
            throw new AnalyticsServiceUnavailableException(exception);
        }
    }

    @Override
    public JsonNode post(String path, Object... uriVariables) {
        try {
            return restClient.post()
                    .uri(path, uriVariables)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException exception) {
            throw new AnalyticsServiceUnavailableException(exception);
        }
    }
}
