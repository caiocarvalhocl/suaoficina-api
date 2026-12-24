package com.suaoficina.serviceorder;


import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceOrderRepository extends JpaRepository<ServiceOrder, Long> {
    @Query("""
            SELECT new com.suaoficina.agenda.AgendaOrder(so.id, so.status, so.expectedDeliveryAt,
                c.name, v.licensePlate, CONCAT(v.brand, ' ', v.model), r.id, r.name,
                SUBSTRING(so.reportedProblem, 1, 120), CASE WHEN :hideAmount = true THEN NULL ELSE so.totalAmount END)
            FROM ServiceOrder so
            JOIN so.client c JOIN so.vehicle v LEFT JOIN so.responsible r
            WHERE so.status IN :statuses AND (:responsibleId IS NULL OR r.id = :responsibleId)
              AND (CAST(:start AS LocalDateTime) IS NULL OR so.expectedDeliveryAt >= :start)
              AND so.expectedDeliveryAt < :end
            ORDER BY so.expectedDeliveryAt ASC, so.id ASC
            """)
    List<com.suaoficina.agenda.AgendaOrder> agendaOrders(List<ServiceOrderStatus> statuses, Long responsibleId,
            LocalDateTime start, LocalDateTime end, boolean hideAmount, Pageable pageable);

    @Query("""
            SELECT new com.suaoficina.agenda.AgendaCounts(
                COUNT(CASE WHEN so.expectedDeliveryAt >= :today AND so.expectedDeliveryAt < :tomorrow THEN 1 ELSE NULL END),
                COUNT(CASE WHEN so.expectedDeliveryAt < :today THEN 1 ELSE NULL END),
                COUNT(CASE WHEN so.expectedDeliveryAt IS NULL AND so.status <> com.suaoficina.serviceorder.ServiceOrderStatus.QUOTE THEN 1 ELSE NULL END))
            FROM ServiceOrder so
            WHERE so.status IN :statuses AND (:responsibleId IS NULL OR so.responsible.id = :responsibleId)
            """)
    com.suaoficina.agenda.AgendaCounts agendaCounts(List<ServiceOrderStatus> statuses, Long responsibleId,
            LocalDateTime today, LocalDateTime tomorrow);

    @Query("""
            SELECT new com.suaoficina.dashboard.DashboardStatusCount(so.status, COUNT(so))
            FROM ServiceOrder so
            WHERE (:responsibleId IS NULL OR so.responsible.id = :responsibleId)
            GROUP BY so.status
            """)
    List<com.suaoficina.dashboard.DashboardStatusCount> dashboardCounts(Long responsibleId);

    @Query("""
            SELECT new com.suaoficina.dashboard.DashboardOrderCard(so.id, c.id, c.name, v.id,
                v.licensePlate, CONCAT(v.brand, ' ', v.model), so.status, so.totalAmount,
                r.id, r.name, so.createdAt)
            FROM ServiceOrder so
            JOIN so.client c JOIN so.vehicle v LEFT JOIN so.responsible r
            WHERE so.status IN :statuses AND (:responsibleId IS NULL OR r.id = :responsibleId)
            ORDER BY so.createdAt DESC, so.id DESC
            """)
    List<com.suaoficina.dashboard.DashboardOrderCard> dashboardOrders(
            List<ServiceOrderStatus> statuses, Long responsibleId, Pageable pageable);

    @Query("SELECT so FROM ServiceOrder so WHERE so.vehicle.id = :vehicleId")
    Page<ServiceOrder> findByVehicleId(@Param("vehicleId") Long vehicleId, Pageable pageable);

    @Query("SELECT COUNT(so) FROM ServiceOrder so WHERE so.status = :status")
    Long countByStatus(@Param("status") ServiceOrderStatus status);

    @Query("""
            SELECT so FROM ServiceOrder so
            LEFT JOIN so.responsible responsible
            WHERE (:status IS NULL OR so.status = :status)
              AND (:paymentStatus IS NULL OR (
                    (so.status = com.suaoficina.serviceorder.ServiceOrderStatus.COMPLETED OR
                     (so.approvedAt IS NOT NULL AND so.status IN (com.suaoficina.serviceorder.ServiceOrderStatus.OPEN,
                      com.suaoficina.serviceorder.ServiceOrderStatus.IN_PROGRESS, com.suaoficina.serviceorder.ServiceOrderStatus.WAITING_PARTS))) AND (
                        (:paymentStatus = 'UNPAID' AND (CASE WHEN EXISTS (SELECT 1 FROM ServiceOrderItem i WHERE i.serviceOrder = so AND i.pendingApproval = true)
                            THEN LEAST(COALESCE(so.approvedTotal, so.totalAmount), GREATEST(0, so.totalAmount -
                                (SELECT COALESCE(SUM(i.totalPrice), 0) FROM ServiceOrderItem i
                                 WHERE i.serviceOrder = so AND i.pendingApproval = true)))
                            ELSE so.totalAmount END) > 0
                            AND (SELECT COALESCE(SUM(p.amount), 0) FROM Payment p
                                 WHERE p.serviceOrder = so AND p.reversedAt IS NULL) = 0)
                        OR (:paymentStatus = 'PARTIAL'
                            AND (SELECT COALESCE(SUM(p.amount), 0) FROM Payment p
                                 WHERE p.serviceOrder = so AND p.reversedAt IS NULL) > 0
                            AND (SELECT COALESCE(SUM(p.amount), 0) FROM Payment p
                                 WHERE p.serviceOrder = so AND p.reversedAt IS NULL) < (CASE WHEN EXISTS (SELECT 1 FROM ServiceOrderItem i WHERE i.serviceOrder = so AND i.pendingApproval = true)
                            THEN LEAST(COALESCE(so.approvedTotal, so.totalAmount), GREATEST(0, so.totalAmount -
                                (SELECT COALESCE(SUM(i.totalPrice), 0) FROM ServiceOrderItem i
                                 WHERE i.serviceOrder = so AND i.pendingApproval = true)))
                            ELSE so.totalAmount END))
                        OR (:paymentStatus = 'PAID'
                            AND (SELECT COALESCE(SUM(p.amount), 0) FROM Payment p
                                 WHERE p.serviceOrder = so AND p.reversedAt IS NULL) >= (CASE WHEN EXISTS (SELECT 1 FROM ServiceOrderItem i WHERE i.serviceOrder = so AND i.pendingApproval = true)
                            THEN LEAST(COALESCE(so.approvedTotal, so.totalAmount), GREATEST(0, so.totalAmount -
                                (SELECT COALESCE(SUM(i.totalPrice), 0) FROM ServiceOrderItem i
                                 WHERE i.serviceOrder = so AND i.pendingApproval = true)))
                            ELSE so.totalAmount END)))))
              AND (:responsibleId IS NULL OR so.responsible.id = :responsibleId)
              AND (:clientId IS NULL OR so.client.id = :clientId)
              AND (:vehicleId IS NULL OR so.vehicle.id = :vehicleId)
              AND (CAST(:createdFrom AS LocalDateTime) IS NULL OR so.createdAt >= :createdFrom)
              AND (CAST(:createdBefore AS LocalDateTime) IS NULL OR so.createdAt < :createdBefore)
              AND (CAST(:completedFrom AS LocalDateTime) IS NULL OR so.completedAt >= :completedFrom)
              AND (CAST(:completedBefore AS LocalDateTime) IS NULL OR so.completedAt < :completedBefore)
              AND (CAST(:expectedFrom AS LocalDateTime) IS NULL OR so.expectedDeliveryAt >= :expectedFrom)
              AND (CAST(:expectedBefore AS LocalDateTime) IS NULL OR so.expectedDeliveryAt < :expectedBefore)
              AND (:productId IS NULL OR EXISTS (
                    SELECT 1 FROM ServiceOrderItem item
                    WHERE item.serviceOrder = so AND item.product.id = :productId))
              AND (:cancellationRequested IS NULL
                    OR (:cancellationRequested = true AND EXISTS (
                            SELECT 1 FROM ServiceOrderCancellationRequest r
                            WHERE r.serviceOrder = so
                              AND r.status = com.suaoficina.serviceorder.ServiceOrderCancellationRequestStatus.PENDING))
                    OR (:cancellationRequested = false AND NOT EXISTS (
                            SELECT 1 FROM ServiceOrderCancellationRequest r
                            WHERE r.serviceOrder = so
                              AND r.status = com.suaoficina.serviceorder.ServiceOrderCancellationRequestStatus.PENDING)))
              AND (
                    LOWER(so.client.name) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR LOWER(so.vehicle.licensePlate) LIKE LOWER(CONCAT('%', CAST(:plateSearch AS String), '%'))
                    OR LOWER(so.vehicle.model) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%')))
            """)
    Page<ServiceOrder> search(@Param("search") String search, @Param("plateSearch") String plateSearch,
            @Param("status") ServiceOrderStatus status, @Param("paymentStatus") String paymentStatus,
            @Param("responsibleId") Long responsibleId,
            @Param("cancellationRequested") Boolean cancellationRequested,
            @Param("clientId") Long clientId, @Param("vehicleId") Long vehicleId, @Param("productId") Long productId,
            @Param("createdFrom") LocalDateTime createdFrom, @Param("createdBefore") LocalDateTime createdBefore,
            @Param("completedFrom") LocalDateTime completedFrom, @Param("completedBefore") LocalDateTime completedBefore,
            @Param("expectedFrom") LocalDateTime expectedFrom, @Param("expectedBefore") LocalDateTime expectedBefore,
            Pageable pageable);

    @Query("""
            SELECT new com.suaoficina.serviceorder.CompletedOrderTotals(
                COUNT(so), SUM(so.servicesAmount), SUM(so.partsAmount), SUM(so.discountAmount), SUM(so.totalAmount))
            FROM ServiceOrder so
            WHERE so.status = com.suaoficina.serviceorder.ServiceOrderStatus.COMPLETED
              AND so.completedAt >= :start AND so.completedAt < :end
            """)
    CompletedOrderTotals totalsOfCompletedBetween(@Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query(value = """
            SELECT mechanic_id AS "mechanicId", mechanic_name AS "mechanicName",
                   COUNT(*) AS "completedOrders",
                   SUM(labor_revenue) AS "laborRevenue",
                   SUM(total_revenue) AS "totalRevenue",
                   COUNT(approved_at) AS "approvedOrders",
                   COALESCE(SUM(completion_seconds), 0) AS "completionSeconds",
                   CASE WHEN COUNT(commission_percent) = COUNT(*) AND MIN(commission_percent) = MAX(commission_percent)
                        THEN MIN(commission_percent) ELSE NULL END AS "commissionPercent",
                   SUM(ROUND(labor_revenue * commission_percent / 100, 2)) AS "commissionAmount"
            FROM (
                SELECT so.responsible_id AS mechanic_id,
                       COALESCE(u.name, 'Sem mecânico responsável') AS mechanic_name,
                       CASE WHEN COALESCE(so.services_amount, 0) + COALESCE(so.parts_amount, 0) = 0 THEN 0
                           ELSE ROUND(CAST(COALESCE(so.total_amount, 0) * COALESCE(so.services_amount, 0)
                               AS NUMERIC(38, 16)) /
                               (COALESCE(so.services_amount, 0) + COALESCE(so.parts_amount, 0)), 2)
                           END AS labor_revenue,
                       COALESCE(so.total_amount, 0) AS total_revenue,
                       so.approved_at,
                       CAST(EXTRACT(EPOCH FROM (so.completed_at - so.approved_at)) AS NUMERIC(38, 6)) AS completion_seconds,
                       CASE WHEN so.commission_snapshotted THEN so.commission_percent ELSE u.commission_percent END AS commission_percent
                FROM service_orders so
                LEFT JOIN users u ON u.id = so.responsible_id
                WHERE so.status = 'COMPLETED'
                  AND so.completed_at >= :start AND so.completed_at < :end
                  AND (CAST(:responsibleId AS BIGINT) IS NULL OR so.responsible_id = CAST(:responsibleId AS BIGINT))
            ) orders
            GROUP BY mechanic_id, mechanic_name
            ORDER BY "totalRevenue" DESC, "mechanicName", mechanic_id
            """, nativeQuery = true)
    List<MechanicProductivityTotals> productivityOfCompletedBetween(@Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end, @Param("responsibleId") Long responsibleId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT so FROM ServiceOrder so WHERE so.id = :id")
    Optional<ServiceOrder> findByIdWithLock(@Param("id") Long id);

    boolean existsByVehicleId(Long id);

    boolean existsByUserId(Long id);

    boolean existsByResponsibleId(Long id);

    boolean existsByApprovedById(Long id);
}
