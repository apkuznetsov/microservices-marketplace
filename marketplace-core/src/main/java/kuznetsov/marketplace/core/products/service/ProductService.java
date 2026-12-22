package kuznetsov.marketplace.core.products.service;

import kuznetsov.marketplace.core.products.dto.ProductDto;
import kuznetsov.marketplace.core.products.dto.ProductDtoPage;

public interface ProductService {

    ProductDto addSellerProduct(String sellerEmail, ProductDto productDto);

    ProductDto updateSellerProductById(String sellerEmail, long productId, ProductDto productDto);

    ProductDto getProductById(long productId);

    ProductDtoPage getPagedProductsByCategoryId(long categoryId, int pageNum);

}
