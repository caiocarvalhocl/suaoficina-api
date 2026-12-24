package com.suaoficina.user;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> lockById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.email = :email")
    Optional<User> lockByEmail(@Param("email") String email);

    boolean existsByEmail(String email);

    @Query("""
            SELECT u FROM User u
            WHERE (:active IS NULL OR u.active = :active)
              AND (:role IS NULL OR u.role = :role)
              AND (CAST(:createdFrom AS LocalDateTime) IS NULL OR u.createdAt >= :createdFrom)
              AND (CAST(:createdBefore AS LocalDateTime) IS NULL OR u.createdAt < :createdBefore)
              AND (LOWER(u.name) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%'))
                    OR LOWER(u.email) LIKE LOWER(CONCAT('%', CAST(:search AS String), '%')))
            """)
    Page<User> search(@Param("search") String search, @Param("active") Boolean active, @Param("role") Role role,
            @Param("createdFrom") LocalDateTime createdFrom, @Param("createdBefore") LocalDateTime createdBefore,
            Pageable pageable);

    List<User> findByRoleAndActiveTrueOrderByNameAsc(Role role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.role = :role AND u.active = true ORDER BY u.id")
    List<User> lockActiveByRole(@Param("role") Role role);

    long countByRoleAndActiveTrue(Role role);
}
