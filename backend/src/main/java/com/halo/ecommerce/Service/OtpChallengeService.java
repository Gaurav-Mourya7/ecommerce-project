package com.halo.ecommerce.Service;

import com.halo.ecommerce.Domain.OtpPurpose;
import com.halo.ecommerce.Entity.OtpChallenge;
import com.halo.ecommerce.Repository.OtpChallengeRepository;
import com.halo.ecommerce.Utils.OtpUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

@Service
public class OtpChallengeService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String INVALID_OTP_MESSAGE = "Invalid or expired OTP";

    private final OtpChallengeRepository repository;
    private final EmailService emailService;
    private final byte[] hmacSecret;
    private final Duration ttl;
    private final Duration resendCooldown;
    private final Duration resendWindow;
    private final int maxAttempts;
    private final int maxSendsPerWindow;
    private final Clock clock;
    private final SecureRandom secureRandom;

    @Autowired
    public OtpChallengeService(
            OtpChallengeRepository repository,
            EmailService emailService,
            @Value("${app.auth.otp.hmac-secret:}") String hmacSecret,
            @Value("${app.auth.otp.ttl:PT5M}") Duration ttl,
            @Value("${app.auth.otp.max-attempts:5}") int maxAttempts,
            @Value("${app.auth.otp.resend-cooldown:PT1M}") Duration resendCooldown,
            @Value("${app.auth.otp.resend-window:PT15M}") Duration resendWindow,
            @Value("${app.auth.otp.max-sends-per-window:5}") int maxSendsPerWindow
    ) {
        this(repository, emailService, hmacSecret, ttl, maxAttempts, resendCooldown,
                resendWindow, maxSendsPerWindow, Clock.systemUTC(), new SecureRandom());
    }

    OtpChallengeService(
            OtpChallengeRepository repository,
            EmailService emailService,
            String hmacSecret,
            Duration ttl,
            int maxAttempts,
            Duration resendCooldown,
            Duration resendWindow,
            int maxSendsPerWindow,
            Clock clock,
            SecureRandom secureRandom
    ) {
        this.repository = repository;
        this.emailService = emailService;
        this.hmacSecret = hmacSecret == null ? new byte[0] : hmacSecret.getBytes(StandardCharsets.UTF_8);
        this.ttl = ttl;
        this.maxAttempts = maxAttempts;
        this.resendCooldown = resendCooldown;
        this.resendWindow = resendWindow;
        this.maxSendsPerWindow = maxSendsPerWindow;
        this.clock = clock;
        this.secureRandom = secureRandom;

        if (this.hmacSecret.length < 32) {
            throw new IllegalStateException("OTP HMAC secret must be configured with at least 32 bytes");
        }
        if (ttl.isZero() || ttl.isNegative() || maxAttempts < 1
                || resendCooldown.isNegative() || resendWindow.isZero() || resendWindow.isNegative()
                || maxSendsPerWindow < 1) {
            throw new IllegalArgumentException("OTP challenge settings are invalid");
        }
    }

    @Transactional(noRollbackFor = OtpChallengeException.class)
    public void issue(String email, OtpPurpose purpose) {
        String normalizedEmail = normalizeEmail(email);
        Instant now = clock.instant();
        Optional<OtpChallenge> found = repository.findByEmailAndPurpose(normalizedEmail, purpose);
        OtpChallenge challenge = found.orElseGet(OtpChallenge::new);

        int sendCount;
        Instant windowStarted;
        if (found.isEmpty()) {
            sendCount = 1;
            windowStarted = now;
        } else {
            windowStarted = challenge.getResendWindowStartedAt();
            sendCount = challenge.getResendCount();
            if (windowStarted == null || !now.isBefore(windowStarted.plus(resendWindow))) {
                windowStarted = now;
                sendCount = 0;
            }
            Instant lastSentAt = challenge.getLastSentAt();
            if (lastSentAt != null && now.isBefore(lastSentAt.plus(resendCooldown))) {
                throw new OtpChallengeException("Please wait before requesting another OTP");
            }
            if (sendCount >= maxSendsPerWindow) {
                throw new OtpChallengeException("OTP request limit reached");
            }
            sendCount++;
        }

        String otp = OtpUtil.generateOtp(secureRandom);
        challenge.setEmail(normalizedEmail);
        challenge.setPurpose(purpose);
        challenge.setOtpDigest(digest(normalizedEmail, purpose, otp));
        challenge.setCreatedAt(now);
        challenge.setExpiresAt(now.plus(ttl));
        challenge.setFailedAttempts(0);
        challenge.setResendCount(sendCount);
        challenge.setResendWindowStartedAt(windowStarted);
        challenge.setLastSentAt(now);
        challenge.setConsumedAt(null);

        repository.saveAndFlush(challenge);
        String subject = "Gaurav Market verification code";
        String text = "Your verification code is " + otp + ". It expires in " + ttl.toMinutes() + " minutes.";
        try {
            emailService.sendVerificationOtpEmail(normalizedEmail, otp, subject, text);
        } catch (Exception exception) {
            throw new OtpDeliveryException();
        }
    }

    @Transactional(noRollbackFor = OtpChallengeException.class)
    public void verify(String email, OtpPurpose purpose, String otp) {
        String normalizedEmail = normalizeEmail(email);
        Instant now = clock.instant();
        OtpChallenge challenge = repository.findByEmailAndPurpose(normalizedEmail, purpose)
                .orElseThrow(() -> new OtpChallengeException(INVALID_OTP_MESSAGE));

        if (challenge.getConsumedAt() != null || !challenge.getExpiresAt().isAfter(now)
                || challenge.getFailedAttempts() >= maxAttempts) {
            throw new OtpChallengeException(INVALID_OTP_MESSAGE);
        }

        String suppliedDigest = digest(normalizedEmail, purpose, otp == null ? "" : otp);
        boolean matches = MessageDigest.isEqual(
                challenge.getOtpDigest().getBytes(StandardCharsets.US_ASCII),
                suppliedDigest.getBytes(StandardCharsets.US_ASCII)
        );
        if (!matches) {
            int updated = repository.incrementFailedAttemptsIfActive(challenge.getId(), now, maxAttempts);
            if (updated != 1) {
                throw new OtpChallengeException(INVALID_OTP_MESSAGE);
            }
            throw new OtpChallengeException(INVALID_OTP_MESSAGE);
        }

        int consumed = repository.consumeIfActive(challenge.getId(), now, maxAttempts);
        if (consumed != 1) {
            throw new OtpChallengeException(INVALID_OTP_MESSAGE);
        }
    }

    public static String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new OtpChallengeException(INVALID_OTP_MESSAGE);
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String digest(String email, OtpPurpose purpose, String otp) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(hmacSecret, HMAC_ALGORITHM));
            String message = email + "\n" + purpose.name() + "\n" + otp;
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("OTP digest could not be calculated");
        }
    }

    private static final class OtpDeliveryException extends RuntimeException {
        private OtpDeliveryException() {
            super("OTP delivery failed");
        }
    }
}
