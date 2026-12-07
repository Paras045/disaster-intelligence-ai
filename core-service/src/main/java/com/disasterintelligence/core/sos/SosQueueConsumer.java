package com.disasterintelligence.core.sos;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

@Component
@ConditionalOnProperty(
        prefix = "sos.queue",
        name = "consumer-enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class SosQueueConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(SosQueueConsumer.class);

    private final SqsClient sqs;
    private final SosQueueProvisioner queues;
    private final SosQueueProperties properties;
    private final ObjectMapper objectMapper;
    private final SosReportProcessor processor;

    public SosQueueConsumer(
            SqsClient sqs,
            SosQueueProvisioner queues,
            SosQueueProperties properties,
            ObjectMapper objectMapper,
            SosReportProcessor processor
    ) {
        this.sqs = sqs;
        this.queues = queues;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.processor = processor;
    }

    @Scheduled(
            fixedDelayString = "${sos.queue.poll-delay-milliseconds:1000}",
            initialDelayString = "${sos.queue.initial-delay-milliseconds:5000}"
    )
    public void poll() {
        try {
            String queueUrl = queues.ensureQueues().reportsQueueUrl();
            var response = sqs.receiveMessage(ReceiveMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .maxNumberOfMessages(10)
                    .waitTimeSeconds(2)
                    .visibilityTimeout(properties.visibilityTimeoutSeconds())
                    .build());
            for (Message message : response.messages()) {
                processMessage(queueUrl, message);
            }
        } catch (SdkException exception) {
            LOGGER.error("Could not poll the SOS SQS queue; polling will retry", exception);
        }
    }

    private void processMessage(String queueUrl, Message message) {
        try {
            SosReportMessage report = objectMapper.readValue(message.body(), SosReportMessage.class);
            processor.process(report);
            sqs.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
        } catch (JsonProcessingException | RuntimeException exception) {
            LOGGER.error(
                    "Could not process SOS SQS message {}; it will be retried and redriven on exhaustion",
                    message.messageId(),
                    exception
            );
        }
    }
}
