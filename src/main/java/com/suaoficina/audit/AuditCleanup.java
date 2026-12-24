package com.suaoficina.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class AuditCleanup {
    private final AuditEventRepository events;
    private final Clock clock;

    @Value("${app.audit-retention-days}")
    private long retentionDays;

    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void cleanExpired() {
        events.deleteBefore(LocalDateTime.now(clock).minusDays(retentionDays));
    }
}
