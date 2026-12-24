package com.suaoficina.product;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {
    @Query("SELECT m FROM StockMovement m WHERE m.product.id = :productId")
    Page<StockMovement> findByProductId(@Param("productId") Long productId, Pageable pageable);

    @Query("SELECT m FROM StockMovement m WHERE m.product.id = :productId AND m.supplier.id = :supplierId")
    Page<StockMovement> findByProductIdAndSupplierId(@Param("productId") Long productId,
            @Param("supplierId") Long supplierId, Pageable pageable);

    boolean existsByProductId(Long id);

    boolean existsByUserId(Long id);
}
