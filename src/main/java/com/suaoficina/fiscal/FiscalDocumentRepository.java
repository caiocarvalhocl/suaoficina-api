package com.suaoficina.fiscal;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.*;

public interface FiscalDocumentRepository extends JpaRepository<FiscalDocument, Long> {
    boolean existsByServiceOrderIdAndTypeAndStatus(Long orderId, FiscalDocumentType type, FiscalDocumentStatus status);

    List<FiscalDocument> findAllByServiceOrderIdOrderByIssuedAtDescIdDesc(Long orderId);
    List<FiscalDocument> findAllBySaleIdOrderByIssuedAtDescIdDesc(Long saleId);
    boolean existsBySaleIdAndTypeAndStatus(Long saleId, FiscalDocumentType type, FiscalDocumentStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from FiscalDocument d where d.id = :id")
    Optional<FiscalDocument> lock(@Param("id") Long id);

    @EntityGraph(attributePaths = {"serviceOrder", "serviceOrder.client", "sale", "sale.client"})
    @Query("""
            select d from FiscalDocument d left join d.serviceOrder o left join d.sale s
            where (:type is null or d.type = :type)
              and (:status is null or d.status = :status)
              and (:orderId is null or o.id = :orderId)
              and (:saleId is null or s.id = :saleId)
              and (cast(:from as LocalDateTime) is null or d.issuedAt >= :from)
              and (cast(:before as LocalDateTime) is null or d.issuedAt < :before)
            """)
    Page<FiscalDocument> search(@Param("type") FiscalDocumentType type, @Param("status") FiscalDocumentStatus status,
            @Param("orderId") Long orderId, @Param("saleId") Long saleId,
            @Param("from") LocalDateTime from, @Param("before") LocalDateTime before, Pageable pageable);
}
