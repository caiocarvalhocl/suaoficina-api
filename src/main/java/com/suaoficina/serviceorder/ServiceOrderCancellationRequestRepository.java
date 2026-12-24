package com.suaoficina.serviceorder;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceOrderCancellationRequestRepository
        extends JpaRepository<ServiceOrderCancellationRequest, Long> {

    @Query("""
            SELECT r FROM ServiceOrderCancellationRequest r
            JOIN FETCH r.requestedBy
            WHERE r.serviceOrder.id = :orderId
              AND r.status = com.suaoficina.serviceorder.ServiceOrderCancellationRequestStatus.PENDING
            """)
    Optional<ServiceOrderCancellationRequest> findPendingByServiceOrderId(@Param("orderId") Long orderId);

    @Query("""
            SELECT r FROM ServiceOrderCancellationRequest r
            JOIN FETCH r.requestedBy
            WHERE r.serviceOrder.id IN :orderIds
              AND r.status = com.suaoficina.serviceorder.ServiceOrderCancellationRequestStatus.PENDING
            """)
    List<ServiceOrderCancellationRequest> findPendingByServiceOrderIds(
            @Param("orderIds") Collection<Long> orderIds);

    @Query("""
            SELECT r FROM ServiceOrderCancellationRequest r
            JOIN FETCH r.requestedBy
            LEFT JOIN FETCH r.decidedBy
            WHERE r.serviceOrder.id = :orderId
            ORDER BY r.requestedAt, r.id
            """)
    List<ServiceOrderCancellationRequest> findAllByServiceOrderId(@Param("orderId") Long orderId);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"requestedBy", "decidedBy"})
    org.springframework.data.domain.Page<ServiceOrderCancellationRequest> findByStatus(
            ServiceOrderCancellationRequestStatus status, org.springframework.data.domain.Pageable pageable);

    boolean existsByRequestedById(Long id);

    boolean existsByDecidedById(Long id);
}
