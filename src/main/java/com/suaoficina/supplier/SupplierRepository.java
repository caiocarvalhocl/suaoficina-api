package com.suaoficina.supplier;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Supplier e WHERE e.id = :id")
    Optional<Supplier> findByIdWithLock(@Param("id") Long id);

    boolean existsByNameKeyAndActiveTrue(String nameKey);
    boolean existsByNameKeyAndActiveTrueAndIdNot(String nameKey, Long id);
    boolean existsByDocument(String document);
    boolean existsByDocumentAndIdNot(String document, Long id);
    long countByActiveTrue();

    @Query("""
            SELECT e FROM Supplier e WHERE (:active IS NULL OR e.active = :active)
                AND (LOWER(e.name) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR LOWER(e.document) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR LOWER(e.phone) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR LOWER(e.email) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR LOWER(REPLACE(REPLACE(REPLACE(e.document, '.', ''), '/', ''), '-', '')) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%')))
            """)
    Page<Supplier> search(@Param("search") String search, @Param("active") Boolean active, Pageable pageable);
}
