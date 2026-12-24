package com.suaoficina.serviceorder;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class QuoteLinkCleanup {
    private final QuoteLinkRepository links;
    private final Clock clock;

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void cleanExpired() {
        links.deleteExpired(LocalDateTime.now(clock).minusDays(30));
    }
}
