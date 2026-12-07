package com.disasterintelligence.core.notifications;

public class NotificationDeliveryException extends RuntimeException {

    public NotificationDeliveryException(Throwable cause) {
        super("Notification delivery failed", cause);
    }
}
