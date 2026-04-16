package com.halo.ecommerce.Request;

import lombok.Data;
import com.halo.ecommerce.Domain.OtpPurpose;

@Data
public class LoginOtpRequest {

    private String email;
    private String role;
    private OtpPurpose purpose;

}

