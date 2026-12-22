package kuznetsov.marketplace.core.products.service;

import kuznetsov.marketplace.core.exception.ServiceException;
import kuznetsov.marketplace.core.products.dto.ProductDto;
import org.springframework.stereotype.Component;

@Component
public class ProductValidatorImpl implements ProductValidator {

    @Override
    public void validateOrThrow(ProductProperties productProps, ProductDto productDto) {
        validatePriceOrThrow(productProps, productDto);
        validateImageUrlsOrThrow(productDto);
    }

    private void validatePriceOrThrow(ProductProperties productProps, ProductDto productDto) {
        double productPrice = productDto.getPrice();
        if (productPrice > productProps.getMaxPrice()
                || productPrice < productProps.getMinPrice()) {
            throw new ServiceException(ProductErrorCode.PRODUCT_PRICE_OUT_OF_RANGE);
        }
    }

    private void validateImageUrlsOrThrow(ProductDto productDto) {
        for (String stringImageUrl : productDto.getImageUrls()) {
            if (!UrlValidator.isValid(stringImageUrl)) {
                throw new ServiceException(ProductErrorCode.PRODUCT_NOT_VALID_IMAGE_URL);
            }
        }
    }

}
