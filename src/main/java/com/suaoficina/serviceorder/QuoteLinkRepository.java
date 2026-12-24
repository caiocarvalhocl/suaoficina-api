package com.suaoficina.serviceorder;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface QuoteLinkRepository extends JpaRepository<QuoteLink, Long> {
    Optional<QuoteLink> findByTokenHash(String hash);

    @Query("select q.serviceOrder.id from QuoteLink q where q.tokenHash = :hash")
    Optional<Long> findOrderIdByTokenHash(@Param("hash") String hash);

    Optional<QuoteLink> findFirstByServiceOrderIdOrderByIdDesc(Long id);

    List<QuoteLink> findAllByServiceOrderIdAndDecidedAtIsNullAndRevokedAtIsNull(Long id);

    @Modifying
    @Query("DELETE FROM QuoteLink q WHERE q.expiresAt < :cutoff")
    int deleteExpired(@Param("cutoff") LocalDateTime cutoff);

    boolean existsByCreatedById(Long id);
}
