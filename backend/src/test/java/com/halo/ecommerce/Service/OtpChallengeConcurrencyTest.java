package com.halo.ecommerce.Service;

import com.halo.ecommerce.Domain.OtpPurpose;
import com.halo.ecommerce.Repository.OtpChallengeRepository;
import jakarta.mail.MessagingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
class OtpChallengeConcurrencyTest {
    @Autowired private OtpChallengeService service;
    @Autowired private OtpChallengeRepository repository;
    @MockBean private EmailService emailService;
    private final AtomicReference<String> otp = new AtomicReference<>();

    @BeforeEach
    void setup() throws MessagingException {
        repository.deleteAll();
        doAnswer(invocation -> { otp.set(invocation.getArgument(1)); return null; })
                .when(emailService).sendVerificationOtpEmail(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void concurrentVerificationConsumesChallengeExactlyOnce() throws Exception {
        service.issue("parallel@example.com", OtpPurpose.CUSTOMER_LOGIN);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> first = pool.submit(() -> verifyAfter(start));
            Future<Boolean> second = pool.submit(() -> verifyAfter(start));
            start.countDown();
            int successes = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);
            assertEquals(1, successes);
            assertEquals(1, repository.count());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentResendsSerializeAndLeaveOneCurrentChallenge() throws Exception {
        Instant now = Instant.now();
        var existing = new com.halo.ecommerce.Entity.OtpChallenge();
        existing.setEmail("resend@example.com");
        existing.setPurpose(OtpPurpose.CUSTOMER_LOGIN);
        existing.setOtpDigest("0".repeat(64));
        existing.setCreatedAt(now.minusSeconds(120));
        existing.setExpiresAt(now.plusSeconds(180));
        existing.setFailedAttempts(0);
        existing.setResendCount(1);
        existing.setResendWindowStartedAt(now.minusSeconds(120));
        existing.setLastSentAt(now.minusSeconds(120));
        repository.saveAndFlush(existing);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> first = pool.submit(() -> issueAfter(start));
            Future<Boolean> second = pool.submit(() -> issueAfter(start));
            start.countDown();
            int accepted = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);
            assertEquals(1, accepted);
             var challenge = repository.findAll().get(0);
            assertEquals(2, challenge.getResendCount());
            assertEquals(1, repository.count());
            service.verify("resend@example.com", OtpPurpose.CUSTOMER_LOGIN, otp.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean issueAfter(CountDownLatch start) {
        try {
            start.await();
            service.issue("resend@example.com", OtpPurpose.CUSTOMER_LOGIN);
            return true;
        } catch (OtpChallengeException cooldown) {
            return false;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private boolean verifyAfter(CountDownLatch start) throws InterruptedException {
        start.await();
        try {
            service.verify("parallel@example.com", OtpPurpose.CUSTOMER_LOGIN, otp.get());
            return true;
        } catch (OtpChallengeException rejected) {
            return false;
        }
    }
}
