package com.halo.ecommerce.Domain;

/** Identifies the authentication operation for which an OTP challenge was issued. */
public enum OtpPurpose {
    CUSTOMER_LOGIN,
    CUSTOMER_SIGNUP,
    SELLER_LOGIN,
    SELLER_EMAIL_VERIFICATION
}
