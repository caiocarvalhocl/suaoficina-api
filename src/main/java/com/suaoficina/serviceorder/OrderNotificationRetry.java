package com.suaoficina.serviceorder;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.mail.retry-enabled", havingValue = "true", matchIfMissing = true)
public class OrderNotificationRetry {
    private final ServiceOrderNotificationRepository notifications;
    private final OrderNotificationService service;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${app.mail.retry-interval:5m}")
    public void retry() {
        notifications.findDueIds(ServiceOrderNotification.Status.FAILED, LocalDateTime.now(clock)).forEach(service::retry);
    }
}
