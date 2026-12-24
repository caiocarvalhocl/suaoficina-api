package com.suaoficina.vehicle;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface VehicleRepository extends JpaRepository<Vehicle, Long> {

    String DUE_FOR_REVISION_FROM = "FROM ServiceOrder so JOIN so.vehicle v JOIN v.client c ";

    String LAST_COMPLETED_ORDER_OF_ACTIVE_VEHICLE = "WHERE v.active = true AND c.active = true "
            + "AND so.status = com.suaoficina.serviceorder.ServiceOrderStatus.COMPLETED "
            + "AND so.completedAt IS NOT NULL "
            + "AND NOT EXISTS (SELECT 1 FROM ServiceOrder newer WHERE newer.vehicle = v "
            + "AND newer.status = com.suaoficina.serviceorder.ServiceOrderStatus.COMPLETED "
            + "AND newer.completedAt IS NOT NULL "
            + "AND (newer.completedAt > so.completedAt "
            + "OR (newer.completedAt = so.completedAt AND newer.id > so.id))) ";

    String MONTHS_SINCE_LAST_SERVICE = "((:#{#today.year} - extract(year from so.completedAt)) * 12 "
            + "+ (:#{#today.monthValue} - extract(month from so.completedAt)) "
            + "- CASE WHEN :#{#today.dayOfMonth} < extract(day from so.completedAt) THEN 1 ELSE 0 END)";

    String MONTHS_INTERVAL_REACHED = "(v.revisionIntervalMonths IS NOT NULL "
            + "AND " + MONTHS_SINCE_LAST_SERVICE + " >= v.revisionIntervalMonths)";

    String KM_INTERVAL_REACHED = "(v.revisionIntervalKm IS NOT NULL AND so.entryMileage IS NOT NULL "
            + "AND v.currentMileage IS NOT NULL AND v.currentMileage - so.entryMileage >= v.revisionIntervalKm)";

    String DUE_FOR_REVISION_WHERE = LAST_COMPLETED_ORDER_OF_ACTIVE_VEHICLE
            + "AND (" + MONTHS_INTERVAL_REACHED + " OR " + KM_INTERVAL_REACHED + ")";
    Optional<Vehicle> findByLicensePlate(String licensePlate);

    boolean existsByLicensePlate(String licensePlate);

    boolean existsByChassisNumber(String chassisNumber);

    List<Vehicle> findByClientIdAndActiveTrue(Long clientId);

    List<Vehicle> findByClientId(Long clientId);

    @Query("""
            SELECT v FROM Vehicle v
            WHERE (:active IS NULL OR v.active = :active)
              AND (:clientId IS NULL OR v.client.id = :clientId)
              AND (CAST(:brand AS String) IS NULL OR LOWER(v.brand) LIKE LOWER(CONCAT('%', CAST(:brand AS String), '%')))
              AND (CAST(:model AS String) IS NULL OR LOWER(v.model) LIKE LOWER(CONCAT('%', CAST(:model AS String), '%')))
              AND (:year IS NULL OR v.year = :year)
              AND (CAST(:createdFrom AS LocalDateTime) IS NULL OR v.createdAt >= :createdFrom)
              AND (CAST(:createdBefore AS LocalDateTime) IS NULL OR v.createdAt < :createdBefore)
              AND (LOWER(v.licensePlate) LIKE LOWER(CONCAT('%', CAST(:plateSearch AS String), '%'))
                    OR LOWER(v.brand) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR LOWER(v.model) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%')))
            """)
    Page<Vehicle> search(@Param("search") String search, @Param("plateSearch") String plateSearch,
            @Param("active") Boolean active, @Param("clientId") Long clientId, @Param("brand") String brand,
            @Param("model") String model, @Param("year") String year,
            @Param("createdFrom") LocalDateTime createdFrom, @Param("createdBefore") LocalDateTime createdBefore,
            Pageable pageable);

    @Query("SELECT COUNT(1) FROM Vehicle v WHERE v.active = true")
    Long countActiveVehicles();

    @Query(value = "SELECT new com.suaoficina.vehicle.VehicleRevisionRow(c.id, c.name, c.phone, v.id, v.licensePlate, "
            + "v.brand, v.model, v.currentMileage, v.revisionIntervalMonths, v.revisionIntervalKm, "
            + "so.id, so.completedAt, so.entryMileage) "
            + DUE_FOR_REVISION_FROM + DUE_FOR_REVISION_WHERE + " ORDER BY so.completedAt ASC, v.id ASC",
            countQuery = "SELECT COUNT(so) " + DUE_FOR_REVISION_FROM + DUE_FOR_REVISION_WHERE)
    Page<VehicleRevisionRow> findDueForRevision(@Param("today") LocalDate today, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Vehicle e WHERE e.id = :id")
    Optional<Vehicle> lockById(@Param("id") Long id);
}
