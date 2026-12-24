package com.suaoficina.serviceorder;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ServiceOrderDecisionRepository extends JpaRepository<ServiceOrderDecision, Long> {

    @Query("""
            SELECT d FROM ServiceOrderDecision d
            LEFT JOIN FETCH d.decidedBy
            WHERE d.serviceOrder.id = :orderId
            ORDER BY d.decidedAt, d.id
            """)
    List<ServiceOrderDecision> findAllByServiceOrderId(@Param("orderId") Long orderId);

    boolean existsByDecidedById(Long id);
}
