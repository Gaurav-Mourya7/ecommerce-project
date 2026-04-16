package com.halo.ecommerce.Controller;

import com.halo.ecommerce.Domain.AccountStatus;
import com.halo.ecommerce.Entity.Seller;
import com.halo.ecommerce.Entity.SellerReport;
import com.halo.ecommerce.Exceptions.SellerException;
import com.halo.ecommerce.Request.LoginRequest;
import com.halo.ecommerce.Response.AuthResponse;
import com.halo.ecommerce.Service.AuthService;
import com.halo.ecommerce.Service.SellerReportService;
import com.halo.ecommerce.Service.SellerService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/sellers")
@RequiredArgsConstructor
public class SellerController {


    private final SellerService sellerService;
    private final AuthService authService;
    private final SellerReportService sellerReportService;

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> loginSeller(@RequestBody LoginRequest loginRequest) throws Exception {

        loginRequest.setEmail("seller_" + loginRequest.getEmail());
        AuthResponse authResponse = authService.signing(loginRequest);
        return ResponseEntity.ok(authResponse);
    }

    @PatchMapping("verify/otp")
    public ResponseEntity<Seller> verifySellerEmail(@RequestBody com.halo.ecommerce.Request.LoginRequest request) throws Exception {
        Seller seller = sellerService.verifyEmail(request.getEmail(),request.getOtp());
        return new ResponseEntity<>(seller, HttpStatus.OK);
    }

    @PostMapping
    public ResponseEntity<Seller> createSeller(@RequestBody Seller seller) throws Exception {
        Seller savedSeller = sellerService.createSeller(seller);
        return new ResponseEntity<>(savedSeller,HttpStatus.CREATED);
    }

    @GetMapping("/id/{id}")
    public ResponseEntity<Seller> getSellerById(@PathVariable Long id) throws SellerException {

        Seller seller = sellerService.getSellerById(id);
        return new ResponseEntity<>(seller,HttpStatus.OK);
    }

    @GetMapping("/profile")
    public ResponseEntity<Seller> getSellerByJwt(@RequestHeader("Authorization") String jwt) throws Exception {

       Seller seller = sellerService.getSellerProfile(jwt);
       return new ResponseEntity<>(seller,HttpStatus.OK);
    }

    @GetMapping("/report")
    public ResponseEntity<SellerReport> getSellerByReport(@RequestHeader("Authorization") String jwt)throws Exception {

       Seller seller = sellerService.getSellerProfile(jwt);
        SellerReport sellerReport = sellerReportService.getSellerReport(seller);
       return new ResponseEntity<>(sellerReport,HttpStatus.OK);
    }

    @GetMapping
    public ResponseEntity<List<Seller>> getAllSellers(@RequestParam(required = false) AccountStatus status){
        List<Seller> sellers = sellerService.getAllSellers(status);
        return ResponseEntity.ok(sellers);
    }

    @PatchMapping
    public ResponseEntity<Seller> updateSellers(@RequestHeader("Authorization") String jwt, @RequestBody Seller seller) throws Exception {

        Seller profile = sellerService.getSellerProfile(jwt);
        Seller updateSeller = sellerService.updateSeller(profile.getId(),seller);
        return ResponseEntity.ok(updateSeller);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteSeller(@PathVariable Long id) throws Exception {

        sellerService.deleteSeller(id);
        return ResponseEntity.noContent().build();
    }

}
