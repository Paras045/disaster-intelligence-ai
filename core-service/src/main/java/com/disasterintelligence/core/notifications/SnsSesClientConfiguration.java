package com.disasterintelligence.core.notifications;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.sns.SnsClient;

import java.net.URI;

@Configuration
@ConditionalOnProperty(
        prefix = "notifications.sns-ses",
        name = "enabled",
        havingValue = "true"
)
public class SnsSesClientConfiguration {

    @Bean
    SnsClient alertsSnsClient(SnsSesNotificationProperties properties) {
        var builder = SnsClient.builder()
                .region(Region.of(properties.region()));
        configureEndpointAndCredentials(builder, properties);
        return builder.build();
    }

    @Bean
    SesClient alertsSesClient(SnsSesNotificationProperties properties) {
        var builder = SesClient.builder()
                .region(Region.of(properties.region()));
        configureEndpointAndCredentials(builder, properties);
        return builder.build();
    }

    private void configureEndpointAndCredentials(
            software.amazon.awssdk.awscore.client.builder.AwsClientBuilder<?, ?> builder,
            SnsSesNotificationProperties properties
    ) {
        if (properties.endpoint() != null && !properties.endpoint().isBlank()) {
            builder.endpointOverride(URI.create(properties.endpoint()));
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(properties.accessKey(), properties.secretKey())
            ));
        } else {
            builder.credentialsProvider(DefaultCredentialsProvider.create());
        }
    }
}
