package com.disasterintelligence.core.sos;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.CreateQueueRequest;
import software.amazon.awssdk.services.sqs.model.CreateQueueResponse;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesResponse;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SosQueueProvisionerTest {

    @Mock
    private SqsClient sqs;

    @Test
    void createsDeadLetterQueueAndConfiguresRedrivePolicy() {
        when(sqs.createQueue(any(CreateQueueRequest.class))).thenAnswer(invocation -> {
            CreateQueueRequest request = invocation.getArgument(0);
            return CreateQueueResponse.builder()
                    .queueUrl("http://localstack/" + request.queueName())
                    .build();
        });
        when(sqs.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenReturn(GetQueueAttributesResponse.builder()
                        .attributes(Map.of(
                                QueueAttributeName.QUEUE_ARN,
                                "arn:aws:sqs:us-east-1:000000000000:sos-reports-dlq"
                        ))
                        .build());
        SosQueueProvisioner provisioner = new SosQueueProvisioner(
                sqs,
                new SosQueueProperties(
                        "http://localstack:4566",
                        "us-east-1",
                        "test",
                        "test",
                        "sos-reports",
                        "sos-reports-dlq",
                        3,
                        30,
                        1000,
                        true
                ),
                new ObjectMapper()
        );

        SosQueueUrls urls = provisioner.ensureQueues();

        assertEquals("http://localstack/sos-reports", urls.reportsQueueUrl());
        assertEquals("http://localstack/sos-reports-dlq", urls.deadLetterQueueUrl());
        ArgumentCaptor<CreateQueueRequest> requests =
                ArgumentCaptor.forClass(CreateQueueRequest.class);
        verify(sqs, times(2)).createQueue(requests.capture());
        CreateQueueRequest reportsQueue = requests.getAllValues().get(1);
        String redrivePolicy = reportsQueue.attributes().get(QueueAttributeName.REDRIVE_POLICY);
        assertTrue(redrivePolicy.contains("\"maxReceiveCount\":\"3\""));
        assertTrue(redrivePolicy.contains("sos-reports-dlq"));
    }
}
