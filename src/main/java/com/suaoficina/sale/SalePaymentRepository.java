package com.suaoficina.sale;

import com.suaoficina.report.PaymentMethodTotal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface SalePaymentRepository extends JpaRepository<SalePayment, Long> {
    @Query("""
            SELECT new com.suaoficina.report.PaymentMethodTotal(p.method, COUNT(p), SUM(p.amount))
            FROM SalePayment p WHERE p.reversedAt IS NULL AND p.sale.status = COMPLETED
                AND p.paidAt >= :start AND p.paidAt < :end
            GROUP BY p.method
            """)
    List<PaymentMethodTotal> receivedBetween(LocalDateTime start, LocalDateTime end);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM SalePayment p WHERE p.reversedAt >= :start AND p.reversedAt < :end")
    BigDecimal reversedBetween(LocalDateTime start, LocalDateTime end);
}
