package com.suaoficina.client;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

@Repository
public interface ClientRepository extends JpaRepository<Client, Long> {
    Slice<Client> findByActiveTrueOrderByIdAsc(Pageable pageable);
    @Query("SELECT COUNT(c) > 0 FROM Client c WHERE UPPER(c.documentNumber) = UPPER(:documentNumber)")
    boolean existsByDocumentNumber(String documentNumber);

    @Query("""
            SELECT c FROM Client c
            WHERE (:active IS NULL OR c.active = :active)
              AND (CAST(:createdFrom AS LocalDateTime) IS NULL OR c.createdAt >= :createdFrom)
              AND (CAST(:createdBefore AS LocalDateTime) IS NULL OR c.createdAt < :createdBefore)
              AND (LOWER(c.name) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR UPPER(c.documentNumber) LIKE UPPER(CONCAT('%', CAST(:search AS String), '%'))
                    OR (REPLACE(REPLACE(REPLACE(REPLACE(CAST(:search AS String), '.', ''), '/', ''), '-', ''), ' ', '') <> ''
                        AND UPPER(REPLACE(REPLACE(REPLACE(REPLACE(c.documentNumber, '.', ''), '/', ''), '-', ''), ' ', ''))
                            LIKE UPPER(CONCAT('%', REPLACE(REPLACE(REPLACE(REPLACE(CAST(:search AS String), '.', ''), '/', ''), '-', ''), ' ', ''), '%')))
                    OR c.phone LIKE CONCAT('%', CAST(:search AS String), '%'))
            """)
    Page<Client> search(@Param("search") String search, @Param("active") Boolean active,
            @Param("createdFrom") LocalDateTime createdFrom, @Param("createdBefore") LocalDateTime createdBefore,
            Pageable pageable);

    @Query("SELECT COUNT(1) FROM Client c WHERE c.active = true")
    Long countActiveClients();
}
