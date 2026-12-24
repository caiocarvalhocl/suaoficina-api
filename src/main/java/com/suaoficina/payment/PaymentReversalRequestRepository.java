package com.suaoficina.payment;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PaymentReversalRequestRepository extends JpaRepository<PaymentReversalApprovalRequest, Long> {

    Optional<PaymentReversalApprovalRequest> findByPaymentIdAndStatus(Long paymentId, PaymentReversalApprovalRequestStatus status);

    boolean existsByPaymentIdAndStatus(Long paymentId, PaymentReversalApprovalRequestStatus status);

    @Query("SELECT r.payment.id FROM PaymentReversalApprovalRequest r WHERE r.payment.serviceOrder.id = :orderId AND r.status = :status")
    List<Long> findPaymentIdsByOrderAndStatus(@Param("orderId") Long orderId,
            @Param("status") PaymentReversalApprovalRequestStatus status);

    @Query("SELECT r.payment.serviceOrder.id FROM PaymentReversalApprovalRequest r WHERE r.id = :id")
    Optional<Long> findOrderId(@Param("id") Long id);

    @EntityGraph(attributePaths = {"payment", "requestedBy", "decidedBy"})
    List<PaymentReversalApprovalRequest> findByPaymentServiceOrderIdOrderByRequestedAtDescIdDesc(Long orderId);

    @EntityGraph(attributePaths = {"payment", "requestedBy", "decidedBy"})
    @Query("SELECT r FROM PaymentReversalApprovalRequest r WHERE (:status IS NULL OR r.status = :status)")
    Page<PaymentReversalApprovalRequest> search(@Param("status") PaymentReversalApprovalRequestStatus status, Pageable pageable);

    boolean existsByRequestedById(Long id);

    boolean existsByDecidedById(Long id);
}
