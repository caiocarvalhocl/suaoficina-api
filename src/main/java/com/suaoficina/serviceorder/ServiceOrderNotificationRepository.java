package com.suaoficina.serviceorder;

import org.springframework.data.jpa.repository.JpaRepository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ServiceOrderNotificationRepository extends JpaRepository<ServiceOrderNotification, Long> {
    @Query("""
            SELECT n.id FROM ServiceOrderNotification n
            WHERE n.status = :status
              AND n.nextAttemptAt <= :now
            """)
    List<Long> findDueIds(ServiceOrderNotification.Status status, LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from ServiceOrderNotification n where n.id = :id")
    Optional<ServiceOrderNotification> lockById(Long id);

    Optional<ServiceOrderNotification> findFirstByServiceOrderIdAndTypeOrderByIdDesc(
            Long serviceOrderId, ServiceOrderNotification.Type type);
}
