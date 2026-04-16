package com.halo.ecommerce.Controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.halo.ecommerce.Domain.OtpPurpose;
import com.halo.ecommerce.Entity.Seller;
import com.halo.ecommerce.Repository.CartRepository;
import com.halo.ecommerce.Repository.SellerRepository;
import com.halo.ecommerce.Repository.UserRepository;
import com.halo.ecommerce.Service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class OtpAuthenticationIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired CartRepository carts;
    @Autowired SellerRepository sellers;
    @MockitoBean EmailService emailService;
    private final AtomicReference<String> emailedOtp = new AtomicReference<>();

    @BeforeEach
    void setUp() throws Exception {
        carts.deleteAll();
        users.deleteAll();
        sellers.deleteAll();
        doAnswer(invocation -> { emailedOtp.set(invocation.getArgument(1)); return null; })
                .when(emailService).sendVerificationOtpEmail(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void customerSignupAndOtpLoginUseSeparatePurposesAndDoNotReturnCode() throws Exception {
        String email = "new-customer@example.com";
        String sendSignup = mvc.perform(post("/auth/sent/login-signup-otp").contentType(APPLICATION_JSON)
                        .content("""
                                {"email":"new-customer@example.com","role":"ROLE_CUSTOMER","purpose":"CUSTOMER_SIGNUP"}
                                """))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(sendSignup.contains(emailedOtp.get()));
        assertNotNull(emailedOtp.get());
        String wrongOtp = emailedOtp.get().equals("000000") ? "000001" : "000000";
        mvc.perform(post("/auth/signup").contentType(APPLICATION_JSON)
                        .content(mapper.writeValueAsString(java.util.Map.of("email", email, "fullName", "Customer", "otp", wrongOtp))))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/auth/signup").contentType(APPLICATION_JSON)
                        .content(mapper.writeValueAsString(java.util.Map.of("email", email, "fullName", "Customer", "otp", emailedOtp.get()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jwt").isNotEmpty());
        assertNotNull(users.findByEmail(email));
        assertEquals(1, carts.count());

        mvc.perform(post("/auth/sent/login-signup-otp").contentType(APPLICATION_JSON)
                        .content("""
                                {"email":"new-customer@example.com","role":"ROLE_CUSTOMER","purpose":"CUSTOMER_LOGIN"}
                                """))
                .andExpect(status().isOk());
        mvc.perform(post("/auth/signing").contentType(APPLICATION_JSON)
                        .content(mapper.writeValueAsString(java.util.Map.of("email", email, "otp", emailedOtp.get()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jwt").isNotEmpty());
        assertEquals(1, carts.count());
    }

    @Test
    void sellerRegistrationVerificationAndLoginUseDistinctChallenges() throws Exception {
        String email = "seller@example.com";
        String sellerJson = """
                {"email":"seller@example.com","password":"ignored-password","sellerName":"Seller","mobile":"1234567890",
                 "businessDetails":{"businessName":"Shop"},"bankDetails":{"accountHolderName":"Seller","accountNumber":"123","ifscCode":"ABC"},
                 "pickupAddress":{"name":"Seller","address":"1 Main St","city":"Town","state":"State","pinCode":"12345","mobile":"1234567890"},
                 "GSTIN":"GST"}
                """;
        mvc.perform(post("/sellers").contentType(APPLICATION_JSON).content(sellerJson))
                .andExpect(status().isCreated());
        assertNotNull(emailedOtp.get());
        mvc.perform(patch("/sellers/verify/otp").contentType(APPLICATION_JSON)
                        .content(mapper.writeValueAsString(java.util.Map.of("email", email, "otp", emailedOtp.get()))))
                .andExpect(status().isOk());
        Seller seller = sellers.findByEmail(email);
        assertTrue(seller.isEmailVerified());

        mvc.perform(post("/auth/sent/login-signup-otp").contentType(APPLICATION_JSON)
                        .content("""
                                {"email":"seller@example.com","role":"ROLE_SELLER","purpose":"SELLER_LOGIN"}
                                """))
                .andExpect(status().isOk());
        mvc.perform(post("/sellers/login").contentType(APPLICATION_JSON)
                        .content(mapper.writeValueAsString(java.util.Map.of("email", email, "otp", emailedOtp.get()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jwt").isNotEmpty());
    }
}
