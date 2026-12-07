package com.disasterintelligence.core.notifications;

import com.disasterintelligence.core.alerts.Alert;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.Body;
import software.amazon.awssdk.services.ses.model.Content;
import software.amazon.awssdk.services.ses.model.Destination;
import software.amazon.awssdk.services.ses.model.Message;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;

@Service
@ConditionalOnProperty(
        prefix = "notifications.sns-ses",
        name = "enabled",
        havingValue = "true"
)
public class SnsSesNotificationService implements NotificationService {

    private final SnsClient sns;
    private final SesClient ses;
    private final SnsSesNotificationProperties properties;

    public SnsSesNotificationService(
            SnsClient sns,
            SesClient ses,
            SnsSesNotificationProperties properties
    ) {
        this.sns = sns;
        this.ses = ses;
        this.properties = properties;
        requireConfigured(properties.topicArn(), "ALERTS_SNS_TOPIC_ARN");
        requireConfigured(properties.fromEmail(), "ALERTS_SES_FROM_EMAIL");
        requireConfigured(properties.toEmail(), "ALERTS_SES_TO_EMAIL");
    }

    @Override
    public void send(Alert alert) {
        try {
            sns.publish(PublishRequest.builder()
                    .topicArn(properties.topicArn())
                    .subject(snsSubject(alert.getTitle()))
                    .message(alert.getDescription())
                    .build());

            ses.sendEmail(SendEmailRequest.builder()
                    .source(properties.fromEmail())
                    .destination(Destination.builder()
                            .toAddresses(properties.toEmail())
                            .build())
                    .message(Message.builder()
                            .subject(Content.builder().data(alert.getTitle()).build())
                            .body(Body.builder()
                                    .text(Content.builder().data(alert.getDescription()).build())
                                    .build())
                            .build())
                    .build());
        } catch (SdkException exception) {
            throw new NotificationDeliveryException(exception);
        }
    }

    private void requireConfigured(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(propertyName + " must be set when SNS/SES is enabled");
        }
    }

    private String snsSubject(String title) {
        return title.length() <= 100 ? title : title.substring(0, 100);
    }
}
