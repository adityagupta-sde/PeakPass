package com.peakpass.repository;

import com.peakpass.entity.EmailVerificationToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT evt FROM EmailVerificationToken evt
            JOIN FETCH evt.user
            WHERE evt.user.id = :userId
            ORDER BY evt.createdAt DESC, evt.id DESC
            LIMIT 1
            """)
    Optional<EmailVerificationToken> findLatestWithUserByUserIdForUpdate(@Param("userId") Long userId);

    Optional<EmailVerificationToken> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    long countByUserIdAndCreatedAtAfter(Long userId, Instant since);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE EmailVerificationToken evt
            SET evt.usedAt = :now
            WHERE evt.user.id = :userId
              AND evt.usedAt IS NULL
            """)
    int markAllUnusedAsUsed(@Param("userId") Long userId, @Param("now") Instant now);
}
