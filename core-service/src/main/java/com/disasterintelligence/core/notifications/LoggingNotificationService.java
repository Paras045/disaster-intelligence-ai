package com.disasterintelligence.core.notifications;

import com.disasterintelligence.core.alerts.Alert;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(
        prefix = "notifications.sns-ses",
        name = "enabled",
        havingValue = "false",
        matchIfMissing = true
)
public class LoggingNotificationService implements NotificationService {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(LoggingNotificationService.class);

    @Override
    public void send(Alert alert) {
        LOGGER.info(
                "Notification alert [{}] severity={}: {} - {}",
                alert.getDedupeKey(),
                alert.getSeverity(),
                alert.getTitle(),
                alert.getDescription()
        );
    }
}
