package com.disasterintelligence.core.sos;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.CreateQueueRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

import java.util.Map;
import java.util.Objects;

@Component
public class SosQueueProvisioner {

    private final SqsClient sqs;
    private final SosQueueProperties properties;
    private final ObjectMapper objectMapper;
    private volatile SosQueueUrls queueUrls;

    public SosQueueProvisioner(
            SqsClient sqs,
            SosQueueProperties properties,
            ObjectMapper objectMapper
    ) {
        this.sqs = sqs;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public SosQueueUrls ensureQueues() {
        SosQueueUrls cached = queueUrls;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (queueUrls == null) {
                queueUrls = createQueues();
            }
            return queueUrls;
        }
    }

    private SosQueueUrls createQueues() {
        String deadLetterUrl = sqs.createQueue(CreateQueueRequest.builder()
                        .queueName(properties.deadLetterQueueName())
                        .build())
                .queueUrl();
        String deadLetterArn = sqs.getQueueAttributes(GetQueueAttributesRequest.builder()
                        .queueUrl(deadLetterUrl)
                        .attributeNames(QueueAttributeName.QUEUE_ARN)
                        .build())
                .attributes()
                .get(QueueAttributeName.QUEUE_ARN);

        String redrivePolicy = redrivePolicy(deadLetterArn);
        String reportsUrl = sqs.createQueue(CreateQueueRequest.builder()
                        .queueName(properties.queueName())
                        .attributes(Map.of(
                                QueueAttributeName.REDRIVE_POLICY, redrivePolicy,
                                QueueAttributeName.VISIBILITY_TIMEOUT,
                                Integer.toString(properties.visibilityTimeoutSeconds())
                        ))
                        .build())
                .queueUrl();
        return new SosQueueUrls(reportsUrl, deadLetterUrl);
    }

    private String redrivePolicy(String deadLetterArn) {
        String queueArn = Objects.requireNonNull(deadLetterArn, "SQS did not return the DLQ ARN");
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "deadLetterTargetArn", queueArn,
                    "maxReceiveCount", Integer.toString(properties.maxReceiveCount())
            ));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize SQS redrive policy", exception);
        }
    }
}
