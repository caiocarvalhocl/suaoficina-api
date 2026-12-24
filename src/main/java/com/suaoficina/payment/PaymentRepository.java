package com.suaoficina.payment;

import com.suaoficina.report.PaymentMethodTotal;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Query("""
            SELECT new com.suaoficina.report.PaymentMethodTotal(p.method, COUNT(p), SUM(p.amount))
            FROM Payment p WHERE p.reversedAt IS NULL AND p.paidAt >= :start AND p.paidAt < :end
                AND (p.serviceOrder.approvedAt IS NOT NULL OR p.serviceOrder.status = COMPLETED)
            GROUP BY p.method
            """)
    List<PaymentMethodTotal> receivedBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.reversedAt >= :start AND p.reversedAt < :end")
    BigDecimal reversedBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    Optional<Payment> findByServiceOrderIdAndIdempotencyKey(Long serviceOrderId, String idempotencyKey);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.reversedBy
            WHERE p.serviceOrder.id = :orderId
            ORDER BY p.paidAt, p.id
            """)
    List<Payment> findAllByServiceOrderId(@Param("orderId") Long orderId);

    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.user
            LEFT JOIN FETCH p.reversedBy
            WHERE p.id = :paymentId AND p.serviceOrder.id = :orderId
            """)
    Optional<Payment> findByIdAndServiceOrderId(@Param("paymentId") Long paymentId, @Param("orderId") Long orderId);

    @Query("SELECT SUM(p.amount) FROM Payment p WHERE p.serviceOrder.id = :orderId AND p.reversedAt IS NULL")
    BigDecimal sumActiveAmountByServiceOrderId(@Param("orderId") Long orderId);

    @Query("""
            SELECT new com.suaoficina.payment.PaidAmount(p.serviceOrder.id, SUM(p.amount))
            FROM Payment p
            WHERE p.serviceOrder.id IN :orderIds AND p.reversedAt IS NULL
            GROUP BY p.serviceOrder.id
            """)
    List<PaidAmount> sumActiveAmountByServiceOrderIds(@Param("orderIds") Collection<Long> orderIds);

    boolean existsByUserId(Long id);

    boolean existsByReversedById(Long id);
}
