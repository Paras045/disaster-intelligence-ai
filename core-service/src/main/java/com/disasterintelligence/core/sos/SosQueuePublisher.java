package com.disasterintelligence.core.sos;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

@Component
public class SosQueuePublisher {

    private final SqsClient sqs;
    private final SosQueueProvisioner queues;
    private final ObjectMapper objectMapper;

    public SosQueuePublisher(
            SqsClient sqs,
            SosQueueProvisioner queues,
            ObjectMapper objectMapper
    ) {
        this.sqs = sqs;
        this.queues = queues;
        this.objectMapper = objectMapper;
    }

    public void publish(SosReportMessage message) {
        try {
            String body = objectMapper.writeValueAsString(message);
            sqs.sendMessage(SendMessageRequest.builder()
                    .queueUrl(queues.ensureQueues().reportsQueueUrl())
                    .messageBody(body)
                    .build());
        } catch (SdkException exception) {
            throw new SosQueueUnavailableException(exception);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize SOS report", exception);
        }
    }
}
