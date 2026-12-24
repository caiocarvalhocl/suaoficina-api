package com.suaoficina.payable;

import com.suaoficina.report.PaymentMethodTotal;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PayableRepository extends JpaRepository<Payable, Long> {
    boolean existsByUserId(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payable p WHERE p.id = :id")
    Optional<Payable> findByIdWithLock(@Param("id") Long id);

    @Query("""
            SELECT p FROM Payable p
            WHERE (:status IS NULL OR p.status = :status)
                AND (:supplierId IS NULL OR p.supplier.id = :supplierId)
                AND (CAST(:dueFrom AS LocalDate) IS NULL OR p.dueDate >= :dueFrom)
                AND (CAST(:dueTo AS LocalDate) IS NULL OR p.dueDate <= :dueTo)
                AND (:overdue IS NULL OR :overdue = CASE WHEN p.status = OPEN AND p.dueDate < :today THEN true ELSE false END)
                AND (LOWER(p.description) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                     OR LOWER(p.invoiceNumber) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%')))
            """)
    Page<Payable> search(@Param("status") PayableStatus status, @Param("supplierId") Long supplierId,
            @Param("dueFrom") LocalDate dueFrom, @Param("dueTo") LocalDate dueTo,
            @Param("overdue") Boolean overdue, @Param("today") LocalDate today, @Param("search") String search,
            Pageable pageable);

    @Query("""
            SELECT new com.suaoficina.payable.PayableSummary(
                COUNT(CASE WHEN p.status = OPEN THEN 1 END),
                COALESCE(SUM(CASE WHEN p.status = OPEN THEN p.amount ELSE 0 END), 0),
                COUNT(CASE WHEN p.status = OPEN AND p.dueDate < :today THEN 1 END),
                COALESCE(SUM(CASE WHEN p.status = OPEN AND p.dueDate < :today THEN p.amount ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN p.status = OPEN AND p.dueDate = :today THEN p.amount ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN p.status = OPEN AND p.dueDate >= :today AND p.dueDate <= :nextWeek THEN p.amount ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN p.status = PAID AND p.paidAt >= :monthStart AND p.paidAt < :monthEnd THEN p.paidAmount ELSE 0 END), 0))
            FROM Payable p
            """)
    PayableSummary summarize(@Param("today") LocalDate today, @Param("nextWeek") LocalDate nextWeek,
            @Param("monthStart") LocalDateTime monthStart, @Param("monthEnd") LocalDateTime monthEnd);

    @Query("""
            SELECT new com.suaoficina.report.PaymentMethodTotal(p.paymentMethod, COUNT(p), SUM(p.paidAmount))
            FROM Payable p WHERE p.status = PAID AND p.paidAt >= :start AND p.paidAt < :end
            GROUP BY p.paymentMethod
            """)
    List<PaymentMethodTotal> paidBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}
