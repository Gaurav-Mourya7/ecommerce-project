package com.halo.ecommerce.Service;

import com.halo.ecommerce.Domain.OtpPurpose;
import com.halo.ecommerce.Entity.OtpChallenge;
import com.halo.ecommerce.Repository.OtpChallengeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OtpChallengeServiceTest {
    private OtpChallengeRepository repository;
    private EmailService emailService;
    private OtpChallengeService service;
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final AtomicReference<String> mailedOtp = new AtomicReference<>();

    @BeforeEach
    void setup() throws Exception {
        repository = mock(OtpChallengeRepository.class);
        emailService = mock(EmailService.class);
        service = new OtpChallengeService(repository, emailService,
                "unit-test-secret-that-is-long-enough-for-hmac", Duration.ofMinutes(5), 2,
                Duration.ofSeconds(30), Duration.ofMinutes(10), 3,
                Clock.fixed(now, ZoneOffset.UTC), new java.security.SecureRandom());
        doAnswer(invocation -> { mailedOtp.set(invocation.getArgument(1)); return null; })
                .when(emailService).sendVerificationOtpEmail(anyString(), anyString(), anyString(), anyString());
        when(repository.findByEmailAndPurpose(anyString(), any())).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(repository.consumeIfActive(anyLong(), any(), anyInt())).thenReturn(1);
        when(repository.incrementFailedAttemptsIfActive(anyLong(), any(), anyInt())).thenReturn(1);
    }

    @Test
    void persistsDigestAndSendsSixDigitOtpThenConsumesOnce() {
        service.issue(" Test@Example.com ", OtpPurpose.CUSTOMER_LOGIN);
        ArgumentCaptor<OtpChallenge> challenge = ArgumentCaptor.forClass(OtpChallenge.class);
        verify(repository).saveAndFlush(challenge.capture());
        assertEquals("test@example.com", challenge.getValue().getEmail());
        assertEquals(64, challenge.getValue().getOtpDigest().length());
        assertNotEquals(mailedOtp.get(), challenge.getValue().getOtpDigest());
        assertTrue(mailedOtp.get().matches("\\d{6}"));
        challenge.getValue().setId(4L);
        when(repository.findByEmailAndPurpose("test@example.com", OtpPurpose.CUSTOMER_LOGIN))
                .thenReturn(Optional.of(challenge.getValue()));
        service.verify("test@example.com", OtpPurpose.CUSTOMER_LOGIN, mailedOtp.get());
        verify(repository).consumeIfActive(eq(4L), eq(now), eq(2));
        challenge.getValue().setConsumedAt(now);
        assertThrows(OtpChallengeException.class,
                () -> service.verify("test@example.com", OtpPurpose.CUSTOMER_LOGIN, mailedOtp.get()));
    }

    @Test
    void rejectsWrongPurposeAndCountsBadAttempts() {
        service.issue("a@example.com", OtpPurpose.CUSTOMER_LOGIN);
        OtpChallenge saved = captureSaved();
        saved.setId(8L);
        when(repository.findByEmailAndPurpose("a@example.com", OtpPurpose.CUSTOMER_LOGIN)).thenReturn(Optional.of(saved));
        assertThrows(OtpChallengeException.class, () -> service.verify("a@example.com", OtpPurpose.SELLER_LOGIN, "123456"));
        assertThrows(OtpChallengeException.class, () -> service.verify("a@example.com", OtpPurpose.CUSTOMER_LOGIN, "000000"));
        verify(repository).incrementFailedAttemptsIfActive(8L, now, 2);
        verify(repository, never()).consumeIfActive(anyLong(), any(), anyInt());
    }

    @Test
    void challengeAtMaximumAttemptsCannotBeTriedAgain() {
        OtpChallenge capped = new OtpChallenge();
        capped.setExpiresAt(now.plusSeconds(1)); capped.setFailedAttempts(2); capped.setOtpDigest("0".repeat(64));
        when(repository.findByEmailAndPurpose("a@example.com", OtpPurpose.CUSTOMER_LOGIN)).thenReturn(Optional.of(capped));
        assertThrows(OtpChallengeException.class, () -> service.verify("a@example.com", OtpPurpose.CUSTOMER_LOGIN, "123456"));
        verify(repository, never()).incrementFailedAttemptsIfActive(anyLong(), any(), anyInt());
    }

    @Test
    void rejectsExpiredAndAlreadyConsumedChallenges() {
        OtpChallenge expired = new OtpChallenge(); expired.setExpiresAt(now); expired.setOtpDigest("x".repeat(64));
        when(repository.findByEmailAndPurpose("a@example.com", OtpPurpose.CUSTOMER_LOGIN)).thenReturn(Optional.of(expired));
        assertThrows(OtpChallengeException.class, () -> service.verify("a@example.com", OtpPurpose.CUSTOMER_LOGIN, "123456"));
        expired.setExpiresAt(now.plusSeconds(1)); expired.setConsumedAt(now);
        assertThrows(OtpChallengeException.class, () -> service.verify("a@example.com", OtpPurpose.CUSTOMER_LOGIN, "123456"));
    }

    @Test
    void resendCooldownRejectsReplacingChallengeTooSoon() {
        OtpChallenge existing = new OtpChallenge(); existing.setEmail("a@example.com"); existing.setPurpose(OtpPurpose.CUSTOMER_LOGIN);
        existing.setLastSentAt(now); existing.setResendCount(1); existing.setResendWindowStartedAt(now);
        when(repository.findByEmailAndPurpose("a@example.com", OtpPurpose.CUSTOMER_LOGIN)).thenReturn(Optional.of(existing));
        assertThrows(OtpChallengeException.class, () -> service.issue("a@example.com", OtpPurpose.CUSTOMER_LOGIN));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void previousCodeDigestIsReplacedOnResendAfterCooldown() throws Exception {
        service.issue("a@example.com", OtpPurpose.CUSTOMER_LOGIN);
        OtpChallenge first = captureSaved();
        String previousOtp = mailedOtp.get();
        String oldDigest = first.getOtpDigest();
        first.setLastSentAt(now.minusSeconds(31));
        first.setResendCount(1);
        first.setResendWindowStartedAt(now);
        when(repository.findByEmailAndPurpose("a@example.com", OtpPurpose.CUSTOMER_LOGIN)).thenReturn(Optional.of(first));
        mailedOtp.set(null);
        service.issue("a@example.com", OtpPurpose.CUSTOMER_LOGIN);
        ArgumentCaptor<OtpChallenge> captor = ArgumentCaptor.forClass(OtpChallenge.class);
        verify(repository, times(2)).saveAndFlush(captor.capture());
        OtpChallenge replacement = captor.getAllValues().get(1);
        assertNotEquals(oldDigest, replacement.getOtpDigest());
        assertEquals(2, replacement.getResendCount());
        assertTrue(mailedOtp.get().matches("\\d{6}"));
        replacement.setId(12L);
        when(repository.findByEmailAndPurpose("a@example.com", OtpPurpose.CUSTOMER_LOGIN)).thenReturn(Optional.of(replacement));
        assertThrows(OtpChallengeException.class,
                () -> service.verify("a@example.com", OtpPurpose.CUSTOMER_LOGIN, previousOtp));
    }

    @Test
    void resendLimitRejectsAdditionalChallenge() {
        OtpChallenge existing = new OtpChallenge();
        existing.setEmail("a@example.com"); existing.setPurpose(OtpPurpose.CUSTOMER_LOGIN);
        existing.setLastSentAt(now.minusSeconds(31)); existing.setResendCount(3); existing.setResendWindowStartedAt(now);
        when(repository.findByEmailAndPurpose("a@example.com", OtpPurpose.CUSTOMER_LOGIN)).thenReturn(Optional.of(existing));
        assertThrows(OtpChallengeException.class, () -> service.issue("a@example.com", OtpPurpose.CUSTOMER_LOGIN));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void emailDeliveryFailureIsNotReportedAsSuccessfulIssue() throws Exception {
        doThrow(new jakarta.mail.MessagingException("provider unavailable")).when(emailService)
                .sendVerificationOtpEmail(anyString(), anyString(), anyString(), anyString());
        assertThrows(RuntimeException.class, () -> service.issue("a@example.com", OtpPurpose.CUSTOMER_LOGIN));
    }

    private OtpChallenge captureSaved() {
        ArgumentCaptor<OtpChallenge> captor = ArgumentCaptor.forClass(OtpChallenge.class);
        verify(repository).saveAndFlush(captor.capture());
        return captor.getValue();
    }
}
