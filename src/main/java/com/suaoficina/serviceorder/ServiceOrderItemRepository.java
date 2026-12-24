package com.suaoficina.serviceorder;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

@Repository
public interface ServiceOrderItemRepository extends JpaRepository<ServiceOrderItem, Long> {

    @Query("""
            SELECT new com.suaoficina.serviceorder.CompletedItemCostTotals(
                SUM(i.unitCost * i.quantity),
                COUNT(CASE WHEN i.type = com.suaoficina.serviceorder.ServiceOrderItemType.PART
                           AND i.product IS NOT NULL AND i.unitCost IS NULL THEN 1 END),
                COUNT(DISTINCT CASE WHEN i.type = com.suaoficina.serviceorder.ServiceOrderItemType.PART
                           AND i.product IS NOT NULL AND i.unitCost IS NULL THEN so.id END))
            FROM ServiceOrderItem i JOIN i.serviceOrder so
            WHERE so.status = com.suaoficina.serviceorder.ServiceOrderStatus.COMPLETED
              AND so.completedAt >= :start AND so.completedAt < :end
            """)
    CompletedItemCostTotals costTotalsOfCompletedBetween(@Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    boolean existsByProductId(Long id);
}
