package com.halo.ecommerce.Repository;

import com.halo.ecommerce.Domain.OtpPurpose;
import com.halo.ecommerce.Entity.OtpChallenge;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface OtpChallengeRepository extends JpaRepository<OtpChallenge, Long> {

    /** Must be called in a transaction; serializes challenge verification and resend updates. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OtpChallenge> findByEmailAndPurpose(String email, OtpPurpose purpose);

    /** Atomic failed-attempt update; zero means the challenge is absent, expired, consumed, or capped. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update OtpChallenge c
               set c.failedAttempts = c.failedAttempts + 1
             where c.id = :id
               and c.consumedAt is null
               and c.expiresAt > :now
               and c.failedAttempts < :maxAttempts
            """)
    int incrementFailedAttemptsIfActive(
            @Param("id") Long id,
            @Param("now") Instant now,
            @Param("maxAttempts") int maxAttempts
    );

    /** Atomic one-time consumption after the service has compared the digest in constant time. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update OtpChallenge c
               set c.consumedAt = :now
             where c.id = :id
               and c.consumedAt is null
               and c.expiresAt > :now
               and c.failedAttempts < :maxAttempts
            """)
    int consumeIfActive(
            @Param("id") Long id,
            @Param("now") Instant now,
            @Param("maxAttempts") int maxAttempts
    );
}
