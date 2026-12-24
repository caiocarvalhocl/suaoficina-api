package com.suaoficina.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {
    @Query("""
            SELECT a FROM AuditEvent a
            WHERE (:event IS NULL OR a.event = :event)
              AND (:actorId IS NULL OR a.actorId = :actorId)
              AND (CAST(:from AS LocalDateTime) IS NULL OR a.occurredAt >= :from)
              AND (CAST(:before AS LocalDateTime) IS NULL OR a.occurredAt < :before)
            """)
    Page<AuditEvent> search(@Param("event") String event, @Param("actorId") Long actorId,
            @Param("from") LocalDateTime from, @Param("before") LocalDateTime before, Pageable pageable);

    @Query("SELECT DISTINCT a.event FROM AuditEvent a ORDER BY a.event")
    List<String> findTypes();

    @Modifying
    @Query("DELETE FROM AuditEvent a WHERE a.occurredAt < :cutoff")
    int deleteBefore(@Param("cutoff") LocalDateTime cutoff);
}
