package com.suaoficina.sale;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import java.time.LocalDateTime;
import java.util.Optional;

public interface SaleRepository extends JpaRepository<Sale, Long> {
    Optional<Sale> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Sale s WHERE s.id = :id")
    Optional<Sale> findByIdWithLock(Long id);

    @Query("""
            SELECT s FROM Sale s LEFT JOIN s.client c
            WHERE (:status IS NULL OR s.status = :status)
              AND (:clientId IS NULL OR c.id = :clientId)
              AND (CAST(:start AS LocalDateTime) IS NULL OR s.createdAt >= :start)
              AND (CAST(:end AS LocalDateTime) IS NULL OR s.createdAt < :end)
              AND (:search = '' OR LOWER(s.customerName) LIKE CONCAT('%', CAST(:search AS String), '%')
                    OR LOWER(c.name) LIKE CONCAT('%', CAST(:search AS String), '%')
                    OR EXISTS (SELECT 1 FROM SaleItem i WHERE i.sale = s
                        AND (LOWER(i.description) LIKE CONCAT('%', CAST(:search AS String), '%')
                            OR LOWER(i.product.name) LIKE CONCAT('%', CAST(:search AS String), '%'))))
            """)
    Page<Sale> search(SaleStatus status, Long clientId, LocalDateTime start, LocalDateTime end,
            String search, Pageable pageable);

    @Query("""
            SELECT new com.suaoficina.sale.SaleTotals(COUNT(s), COALESCE(SUM(s.totalAmount), 0))
            FROM Sale s WHERE s.status = COMPLETED AND s.createdAt >= :start AND s.createdAt < :end
            """)
    SaleTotals totalsBetween(LocalDateTime start, LocalDateTime end);
}
