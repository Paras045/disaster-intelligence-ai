package com.disasterintelligence.core.notifications;

import com.disasterintelligence.core.alerts.Alert;

public interface NotificationService {
    void send(Alert alert);
}
