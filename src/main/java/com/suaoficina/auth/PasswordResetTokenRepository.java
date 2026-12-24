package com.suaoficina.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {
    @Query("SELECT t.userId FROM PasswordResetToken t WHERE t.tokenHash = :hash")
    Optional<Long> findUserIdByHash(@Param("hash") String hash);

    List<PasswordResetToken> findByUserIdAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAtAscIdAsc(
            Long userId, LocalDateTime now);

    @Modifying
    @Query("UPDATE PasswordResetToken t SET t.usedAt = :now WHERE t.tokenHash = :hash AND t.usedAt IS NULL AND t.expiresAt > :now")
    int consume(@Param("hash") String hash, @Param("now") LocalDateTime now);

    @Modifying
    @Query("DELETE FROM PasswordResetToken t WHERE t.userId = :userId")
    void deleteAllByUserId(@Param("userId") Long userId);
}
