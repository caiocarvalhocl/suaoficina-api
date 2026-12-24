package com.suaoficina.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuditEventWriter {
    private final AuditEventRepository events;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void save(AuditEvent event) {
        events.saveAndFlush(event);
    }
}
