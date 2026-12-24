package com.suaoficina.serviceorder;

import com.suaoficina.audit.AuditLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class QuoteLinkRevocation {
    private final QuoteLinkRepository links;
    private final AuditLogger audit;
    private final Clock clock;

    public void revoke(Long orderId, Long actorId) {
        LocalDateTime now = LocalDateTime.now(clock);
        for (QuoteLink link : links.findAllByServiceOrderIdAndDecidedAtIsNullAndRevokedAtIsNull(orderId)) {
            if (!link.getExpiresAt().isAfter(now)) {
                continue;
            }
            link.setRevokedAt(now);
            audit.event("QUOTE_LINK_REVOKED", actorId, "orderId", orderId, "linkId", link.getId());
        }
    }
}
