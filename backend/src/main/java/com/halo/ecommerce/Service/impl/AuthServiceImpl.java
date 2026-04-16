package com.halo.ecommerce.Service.impl;

import com.halo.ecommerce.Config.JwtProvider;
import com.halo.ecommerce.Domain.USER_ROLE;
import com.halo.ecommerce.Domain.OtpPurpose;
import com.halo.ecommerce.Entity.*;
import com.halo.ecommerce.Repository.CartRepository;
import com.halo.ecommerce.Repository.SellerRepository;
import com.halo.ecommerce.Repository.UserRepository;
import com.halo.ecommerce.Request.LoginRequest;
import com.halo.ecommerce.Response.AuthResponse;
import com.halo.ecommerce.Response.SignupRequest;
import com.halo.ecommerce.Service.AuthService;
import com.halo.ecommerce.Service.OtpChallengeService;
import com.halo.ecommerce.Service.OtpChallengeException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;



@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CartRepository cartRepository;
    private final JwtProvider jwtProvider;
    private final OtpChallengeService otpChallengeService;
    private final CustomUserServiceImpl customUserService;
    private final SellerRepository sellerRepository;


    @Override
    public String sentLoginOtp(String email, USER_ROLE role, OtpPurpose requestedPurpose) throws Exception {

        email = email.trim().toLowerCase(java.util.Locale.ROOT);
        if (role != USER_ROLE.ROLE_SELLER && role != USER_ROLE.ROLE_CUSTOMER) {
            throw new BadCredentialsException("Invalid OTP role");
        }
        if (role.equals(USER_ROLE.ROLE_SELLER)) {
            if (requestedPurpose != OtpPurpose.SELLER_LOGIN) throw new BadCredentialsException("Invalid OTP purpose");
            Seller seller = sellerRepository.findByEmail(email);
            if(seller==null){
                throw new Exception("seller not found");
            }
            if (!seller.isEmailVerified() || seller.getAccountStatus() == com.halo.ecommerce.Domain.AccountStatus.SUSPENDED
                    || seller.getAccountStatus() == com.halo.ecommerce.Domain.AccountStatus.DEACTIVATED
                    || seller.getAccountStatus() == com.halo.ecommerce.Domain.AccountStatus.BANNED
                    || seller.getAccountStatus() == com.halo.ecommerce.Domain.AccountStatus.CLOSED) {
                throw new BadCredentialsException("Seller account unavailable");
            }
        } else {
            User existing = userRepository.findByEmail(email);
            if (requestedPurpose == OtpPurpose.CUSTOMER_SIGNUP && existing != null) {
                throw new BadCredentialsException("Account already exists; use login");
            }
            if (requestedPurpose == OtpPurpose.CUSTOMER_LOGIN && existing == null) {
                throw new BadCredentialsException("Invalid credentials");
            }
        }

        if (role.equals(USER_ROLE.ROLE_CUSTOMER)
                && requestedPurpose != OtpPurpose.CUSTOMER_LOGIN && requestedPurpose != OtpPurpose.CUSTOMER_SIGNUP) {
            throw new BadCredentialsException("Invalid OTP purpose");
        }
        otpChallengeService.issue(email, requestedPurpose);
        return "OTP sent";
    }

    @Override
    @Transactional(noRollbackFor = OtpChallengeException.class)
    public String createUser(SignupRequest signupRequest) throws Exception {
        String email = signupRequest.getEmail().trim().toLowerCase(java.util.Locale.ROOT);
        User user = userRepository.findByEmail(email);
        if (user != null) throw new BadCredentialsException("Account already exists; use login");
        otpChallengeService.verify(email, OtpPurpose.CUSTOMER_SIGNUP, signupRequest.getOtp());
        {
            User createdUser = new User();
            createdUser.setFullName(signupRequest.getFullName());
            createdUser.setEmail(email);
            createdUser.setRole(USER_ROLE.ROLE_CUSTOMER);
            createdUser.setMobile("8964765423");
            createdUser.setPassword(passwordEncoder.encode(java.util.UUID.randomUUID().toString()));

            user = userRepository.save(createdUser);

            Cart cart = new Cart();
            cart.setUser(user);
            cartRepository.save(cart);
        }

        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(USER_ROLE.ROLE_CUSTOMER.toString()));

        Authentication authentication = new UsernamePasswordAuthenticationToken(email,null,authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);

        return jwtProvider.generateToken(authentication);
    }

    @Override
    @Transactional(noRollbackFor = OtpChallengeException.class)
    public AuthResponse signing(LoginRequest loginRequest) throws Exception {

        String username = loginRequest.getEmail();
        String otp = loginRequest.getOtp();
        Authentication authentication = authenticate(username,otp);
        SecurityContextHolder.getContext().setAuthentication(authentication);

        String token = jwtProvider.generateToken(authentication);
        AuthResponse authResponse = new AuthResponse();
        authResponse.setJwt(token);
        authResponse.setMessage("Login success");

        Collection<? extends GrantedAuthority> authorities = authentication.getAuthorities();
        String roleName = authorities.isEmpty()?null:authorities.iterator().next().getAuthority();

        authResponse.setRole(USER_ROLE.valueOf(roleName));
        return authResponse;
    }

    private Authentication authenticate(String username, String otp) throws Exception {
        String SELLER_PREFIX="seller_";
        boolean sellerLogin = username.startsWith(SELLER_PREFIX);
        if (sellerLogin){
            username = username.substring(SELLER_PREFIX.length());
        }
        UserDetails userDetails = customUserService.loadUserByUsername(sellerLogin ? SELLER_PREFIX + username : username);
        otpChallengeService.verify(username, sellerLogin ? OtpPurpose.SELLER_LOGIN : OtpPurpose.CUSTOMER_LOGIN, otp);
        if (sellerLogin) {
            Seller seller = sellerRepository.findByEmail(username);
            if (seller == null || !seller.isEmailVerified() || seller.getAccountStatus() == com.halo.ecommerce.Domain.AccountStatus.SUSPENDED
                    || seller.getAccountStatus() == com.halo.ecommerce.Domain.AccountStatus.DEACTIVATED
                    || seller.getAccountStatus() == com.halo.ecommerce.Domain.AccountStatus.BANNED
                    || seller.getAccountStatus() == com.halo.ecommerce.Domain.AccountStatus.CLOSED) {
                throw new BadCredentialsException("Seller account unavailable");
            }
        }

        return new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
    }


}
