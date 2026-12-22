package kuznetsov.marketplace.core.roles.sellers.service;

import kuznetsov.marketplace.core.exception.ServiceException;
import kuznetsov.marketplace.core.roles.sellers.domain.Seller;
import kuznetsov.marketplace.core.roles.sellers.dto.SellerDto;
import kuznetsov.marketplace.core.roles.sellers.repos.SellerRepo;
import kuznetsov.marketplace.core.users.domain.Role;
import kuznetsov.marketplace.core.users.dto.UserDto;
import kuznetsov.marketplace.core.users.service.UserMapper;
import kuznetsov.marketplace.core.users.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SellerServiceImpl implements SellerService {

    private final SellerProperties sellerProperties;
    private final SellerMapper sellerMapper;
    private final SellerValidator sellerValidator;
    private final UserMapper userMapper;

    private final SellerRepo sellerRepo;
    private final UserService userService;

    @Override
    public SellerDto addSellerProfile(String email, SellerDto sellerDto) {
        sellerValidator.validateOrThrow(sellerProperties, sellerDto);

        if (sellerRepo.findByEmail(email).isPresent()) {
            throw new ServiceException(SellerErrorCode.SELLER_ALREADY_EXISTS);
        }

        UserDto sellerAsUser = userService.getUserByEmailOrNull(email);
        if (sellerAsUser == null) {
            sellerAsUser = userService.registerUser(email, Role.SELLER);
        }

        Seller newSeller = sellerMapper.toSeller(sellerDto);
        newSeller.setPublicEmail(email);
        newSeller.setUser(userMapper.toUser(sellerAsUser));
        Seller savedSeller = sellerRepo.saveAndFlush(newSeller);

        return sellerMapper.toSellerDto(savedSeller);
    }

    @Override
    public SellerDto updateSellerById(long sellerId, SellerDto sellerDto) {
        sellerValidator.validateOrThrow(sellerProperties, sellerDto);

        if (!sellerRepo.existsById(sellerId)) {
            throw new ServiceException(SellerErrorCode.SELLER_NOT_FOUND);
        }

        Seller newSeller = sellerMapper.toSeller(sellerDto);
        newSeller.setId(sellerId);
        Seller updatedSeller = sellerRepo.saveAndFlush(newSeller);

        return sellerMapper.toSellerDto(updatedSeller);
    }

    @Override
    public SellerDto getSellerById(long sellerId) {
        Seller seller = sellerRepo.findById(sellerId)
                .orElseThrow(() -> new ServiceException(SellerErrorCode.SELLER_NOT_FOUND));

        return sellerMapper.toSellerDto(seller);
    }

}
