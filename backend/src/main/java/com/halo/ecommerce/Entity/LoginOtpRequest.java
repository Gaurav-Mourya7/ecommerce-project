package com.halo.ecommerce.Entity;

import com.halo.ecommerce.Domain.USER_ROLE;
import lombok.Data;

@Data
public class LoginOtpRequest {

    private Long id;

    private String otp;

    private String email;

    private User user;

    private Seller seller;

    private USER_ROLE role;

}
