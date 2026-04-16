package com.halo.ecommerce.Utils;

import java.security.SecureRandom;

public class OtpUtil {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public static String generateOtp() {
        return generateOtp(SECURE_RANDOM);
    }

    public static String generateOtp(SecureRandom random) {
        return String.format("%06d", random.nextInt(1_000_000));
    }
}
