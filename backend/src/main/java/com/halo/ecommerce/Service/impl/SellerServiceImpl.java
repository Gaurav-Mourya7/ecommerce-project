package com.halo.ecommerce.Service.impl;

import com.halo.ecommerce.Config.JwtProvider;
import com.halo.ecommerce.Domain.AccountStatus;
import com.halo.ecommerce.Domain.USER_ROLE;
import com.halo.ecommerce.Entity.Address;
import com.halo.ecommerce.Entity.Seller;
import com.halo.ecommerce.Exceptions.SellerException;
import com.halo.ecommerce.Repository.AddressReepository;
import com.halo.ecommerce.Repository.SellerRepository;
import com.halo.ecommerce.Service.SellerService;
import com.halo.ecommerce.Service.OtpChallengeService;
import com.halo.ecommerce.Domain.OtpPurpose;
import com.halo.ecommerce.Service.OtpChallengeException;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SellerServiceImpl implements SellerService {

    private final SellerRepository sellerRepository;
    private final JwtProvider jwtProvider;
    private final PasswordEncoder passwordEncoder;
    private final AddressReepository addressReepository;
    private final OtpChallengeService otpChallengeService;

    @Override
    public Seller getSellerProfile(String jwt) throws Exception {

        String email = jwtProvider.getEmailFromJwtToken(jwt);
        return this.getSellerByEmail(email);
    }

    @Override
    @Transactional
    public Seller createSeller(Seller seller) throws Exception {
        seller.setEmail(com.halo.ecommerce.Service.OtpChallengeService.normalizeEmail(seller.getEmail()));

        Seller sellerExist = sellerRepository.findByEmail(seller.getEmail());
        if (sellerExist!=null){
            if (!sellerExist.isEmailVerified() && sellerExist.getAccountStatus() == AccountStatus.PENDING_VERIFICATION) {
                otpChallengeService.issue(sellerExist.getEmail(), OtpPurpose.SELLER_EMAIL_VERIFICATION);
                return sellerExist;
            }
            throw new Exception("seller already exists");
        }

        addressReepository.save(seller.getPickupAddress());

        Seller newSeller = new Seller();
        newSeller.setEmail(seller.getEmail());
        newSeller.setPassword(passwordEncoder.encode(seller.getPassword()));
        newSeller.setSellerName(seller.getSellerName());
        newSeller.setMobile(seller.getMobile());
        newSeller.setPickupAddress(seller.getPickupAddress());
        newSeller.setGSTIN(seller.getGSTIN());
        newSeller.setRole(USER_ROLE.ROLE_SELLER);
        newSeller.setBankDetails(seller.getBankDetails());
        newSeller.setBusinessDetails(seller.getBusinessDetails());

        Seller savedSeller = sellerRepository.save(newSeller);
        otpChallengeService.issue(savedSeller.getEmail(), OtpPurpose.SELLER_EMAIL_VERIFICATION);
        return savedSeller;
    }

    @Override
    public Seller getSellerById(Long id) throws SellerException {

        return sellerRepository.findById(id)
                .orElseThrow(()-> new SellerException("seller not found with id:"+id));
    }

    @Override
    public Seller getSellerByEmail(String email) throws Exception {

        Seller seller = sellerRepository.findByEmail(email);
        if (seller==null){
            throw new Exception("seller not found...");
        }
        return seller;
    }

    @Override
    public List<Seller> getAllSellers(AccountStatus status) {

        return sellerRepository.findByAccountStatus(status);
    }

    @Override
    public Seller updateSeller(Long id, Seller seller) throws Exception {

        Seller existingSeller = this.getSellerById(id);

        if(seller.getEmail() != null){
            existingSeller.setEmail(seller.getEmail());
        }
        if(seller.getSellerName() != null){
            existingSeller.setSellerName(seller.getSellerName());
        }
        if(seller.getMobile() != null){
            existingSeller.setMobile(seller.getMobile());
        }
        if(seller.getBusinessDetails() != null
                && seller.getBusinessDetails().getBusinessName() !=null){

            existingSeller.getBusinessDetails().setBusinessName(
                    seller.getBusinessDetails().getBusinessName());
        }
        if(seller.getBankDetails() != null
                && seller.getBankDetails().getAccountHolderName() !=null
                && seller.getBankDetails().getIfscCode() !=null
                && seller.getBankDetails().getAccountNumber() !=null){

            existingSeller.getBankDetails().setAccountHolderName(
                    seller.getBankDetails().getAccountHolderName());

            existingSeller.getBankDetails().setAccountNumber(
                    seller.getBankDetails().getAccountNumber());


            existingSeller.getBankDetails().setIfscCode(
                    seller.getBankDetails().getIfscCode());
        }
        if(seller.getPickupAddress() != null
                && seller.getPickupAddress().getMobile() != null
                && seller.getPickupAddress().getAddress() != null
                && seller.getPickupAddress().getCity() != null
                && seller.getPickupAddress().getState() != null){

            existingSeller.getPickupAddress().setMobile(seller.getPickupAddress().getMobile());
            existingSeller.getPickupAddress().setAddress(seller.getPickupAddress().getAddress());
            existingSeller.getPickupAddress().setCity(seller.getPickupAddress().getCity());
            existingSeller.getPickupAddress().setState(seller.getPickupAddress().getState());
            existingSeller.getPickupAddress().setPinCode(seller.getPickupAddress().getPinCode());
        }
        if(seller.getGSTIN() !=null){
            existingSeller.setGSTIN(seller.getGSTIN());
        }

        return sellerRepository.save(existingSeller);
    }

    @Override
    public void deleteSeller(Long id) throws Exception {

        Seller seller = getSellerById(id);
        sellerRepository.delete(seller);
    }

    @Override
    @Transactional(noRollbackFor = OtpChallengeException.class)
    public Seller verifyEmail(String email, String otp) throws Exception {

        otpChallengeService.verify(email, OtpPurpose.SELLER_EMAIL_VERIFICATION, otp);
        Seller seller = getSellerByEmail(email);
        seller.setEmailVerified(true);
        return sellerRepository.save(seller);
    }

    @Override
    public Seller updateSellerAccountStatus(Long sellerId, AccountStatus status) throws Exception {

        Seller seller = getSellerById(sellerId);
        seller.setAccountStatus(status);
        return sellerRepository.save(seller);
    }
}
