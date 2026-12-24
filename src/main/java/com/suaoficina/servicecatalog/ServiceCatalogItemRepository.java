package com.suaoficina.servicecatalog;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServiceCatalogItemRepository extends JpaRepository<ServiceCatalogItem, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM ServiceCatalogItem e WHERE e.id = :id")
    Optional<ServiceCatalogItem> findByIdWithLock(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT e FROM ServiceCatalogItem e WHERE e.id = :id")
    Optional<ServiceCatalogItem> findByIdForReference(@Param("id") Long id);

    boolean existsByNameKeyAndActiveTrue(String nameKey);
    boolean existsByNameKeyAndActiveTrueAndIdNot(String nameKey, Long id);

    @Query("""
            SELECT e FROM ServiceCatalogItem e WHERE (:active IS NULL OR e.active = :active)
                AND (LOWER(e.name) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR LOWER(e.description) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%')))
            """)
    Page<ServiceCatalogItem> search(@Param("search") String search, @Param("active") Boolean active, Pageable pageable);
}
