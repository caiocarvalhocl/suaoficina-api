package com.suaoficina.product;


import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {
    Slice<Product> findByActiveTrueOrderByIdAsc(Pageable pageable);

    Optional<Product> findByBarcode(String barcode);

    boolean existsByBarcode(String barcode);

    @Query("SELECT p FROM Product p WHERE p.id <> :id AND p.barcode = :barcode")
    List<Product> findByBarcodeAndIdNot(@Param("barcode") String barcode, @Param("id") Long id);

    @Query("""
            SELECT p FROM Product p LEFT JOIN p.category category
            WHERE (:active IS NULL OR p.active = :active)
              AND (:categoryId IS NULL OR category.id = :categoryId)
              AND (:stockSituation IS NULL
                    OR (:stockSituation = 'LOW' AND p.active = true AND p.stockQuantity <= p.minimumStock)
                    OR (:stockSituation = 'ZERO' AND p.stockQuantity = 0)
                    OR (:stockSituation = 'NORMAL' AND p.stockQuantity > p.minimumStock))
              AND (:filterByMovement = false OR EXISTS (
                    SELECT 1 FROM StockMovement m
                    WHERE m.product = p
                      AND (:movementType IS NULL OR m.type = :movementType)
                      AND (CAST(:movementFrom AS LocalDateTime) IS NULL OR m.createdAt >= :movementFrom)
                      AND (CAST(:movementBefore AS LocalDateTime) IS NULL OR m.createdAt < :movementBefore)))
              AND (LOWER(p.name) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR p.barcode LIKE CONCAT('%', CAST(:search AS String), '%'))
            """)
    Page<Product> search(@Param("search") String search, @Param("active") Boolean active,
            @Param("categoryId") Long categoryId, @Param("stockSituation") String stockSituation,
            @Param("filterByMovement") boolean filterByMovement, @Param("movementType") MovementType movementType,
            @Param("movementFrom") LocalDateTime movementFrom, @Param("movementBefore") LocalDateTime movementBefore,
            Pageable pageable);

    @Query("SELECT p FROM Product p WHERE p.active = true AND p.stockQuantity <= p.minimumStock")
    List<Product> findLowStockProducts();

    @Query("""
            SELECT new com.suaoficina.dashboard.DashboardStockCard(p.id, p.name, p.barcode,
                c.name, p.stockQuantity, p.minimumStock, p.unit)
            FROM Product p LEFT JOIN p.category c
            WHERE p.active = true AND p.stockQuantity <= p.minimumStock
            ORDER BY p.id
            """)
    List<com.suaoficina.dashboard.DashboardStockCard> dashboardLowStock(Pageable pageable);

    @Query("SELECT COUNT(p) FROM Product p WHERE p.active = true AND p.stockQuantity <= p.minimumStock")
    Long countLowStockProducts();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdWithLock(@Param("id") Long id);

    boolean existsByCategoryId(Long id);
}
