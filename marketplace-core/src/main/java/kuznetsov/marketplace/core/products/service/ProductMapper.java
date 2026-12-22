package kuznetsov.marketplace.core.products.service;

import kuznetsov.marketplace.core.products.domain.PreorderInfo;
import kuznetsov.marketplace.core.products.domain.Product;
import kuznetsov.marketplace.core.products.domain.ProductCategory;
import kuznetsov.marketplace.core.products.domain.ProductImageUrl;
import kuznetsov.marketplace.core.products.dto.ProductCategoryDto;
import kuznetsov.marketplace.core.products.dto.ProductDto;
import kuznetsov.marketplace.core.products.dto.ProductDtoPage;
import kuznetsov.marketplace.core.products.dto.ProductPreorderDto;
import kuznetsov.marketplace.core.roles.sellers.domain.Seller;
import kuznetsov.marketplace.core.roles.sellers.dto.SellerDto;
import org.springframework.data.domain.Page;

import java.util.List;
import java.util.stream.Collectors;

public interface ProductMapper {

    default Product toProduct(ProductDto productDto) {
        return Product.builder()
                .title(productDto.getTitle())
                .description(productDto.getDescription())
                .techDescription(productDto.getTechDescription())
                .centPrice((long) (productDto.getPrice() * 100.0))
                .build();
    }

    default Product toProduct(ProductDto productDto, ProductCategory category, Seller seller) {
        Product product = toProduct(productDto);
        product.setCategory(category);
        product.setSeller(seller);

        return product;
    }

    default ProductDto toProductDto(Product product) {
        return toProductDto(product, product.getCategory(), product.getSeller());
    }

    default ProductDto toProductDto(Product product, ProductCategory category, Seller seller) {
        ProductCategoryDto categoryDto = toProductCategoryDto(category);
        SellerDto sellerDto = toProductSellerDto(seller);
        ProductPreorderDto productPreorderDto = toProductPreorderDto(product);

        return ProductDto.builder()
                .id(product.getId())
                .title(product.getTitle())
                .description(product.getDescription())
                .techDescription(product.getTechDescription())
                .categoryId(categoryDto.getId())
                .categoryName(categoryDto.getName())
                .price(product.getCentPrice() / 100.0)
                .sellerName(sellerDto.getName())
                .sellerAddress(sellerDto.getAddress())
                .sellerCountry(sellerDto.getCountry())
                .sellerEmail(sellerDto.getEmail())
                .preorder(productPreorderDto)
                .imageUrls(toImageUrls(product))
                .build();
    }

    default ProductDtoPage toProductDtoPage(Page<Product> productsPage) {
        List<ProductDto> productDtoList = productsPage.getContent().stream()
                .map(this::toProductDto)
                .collect(Collectors.toList());

        return ProductDtoPage.builder()
                .totalProducts(productsPage.getTotalElements())
                .totalProductsPages(productsPage.getTotalPages())
                .productsMaxPageSize(productsPage.getSize())
                .productsPageNumber(productsPage.getNumber() + 1)
                .products(productDtoList)
                .build();
    }

    private List<String> toImageUrls(Product product) {
        List<ProductImageUrl> imageUrls = product.getImageUrls();
        if (imageUrls == null) {
            return List.of();
        }
        return imageUrls.stream()
                .map(ProductImageUrl::getUrl)
                .collect(Collectors.toList());
    }

    private ProductCategoryDto toProductCategoryDto(ProductCategory category) {
        Long categoryId;
        String categoryName;
        if (category != null) {
            categoryId = category.getId();
            categoryName = category.getName();
        } else {
            categoryId = null;
            categoryName = null;
        }

        return ProductCategoryDto.builder()
                .id(categoryId)
                .name(categoryName)
                .build();
    }

    private SellerDto toProductSellerDto(Seller seller) {
        return SellerDto.builder()
                .name(seller.getName())
                .address(seller.getAddress())
                .country(seller.getCountry())
                .email(seller.getPublicEmail())
                .build();
    }

    private ProductPreorderDto toProductPreorderDto(Product product) {
        ProductPreorderDto productPreorderDto;
        PreorderInfo preorderInfo = product.getPreorderInfo();
        if (preorderInfo == null) {
            productPreorderDto = null;
        } else {
            productPreorderDto = ProductPreorderDto.builder()
                    .priceWithoutDiscount(preorderInfo.getCentPriceWithoutDiscount() / 100.0)
                    .preorderStatus(preorderInfo.getPreorderStatus())
                    .preorderExpectedQuantity(preorderInfo.getPreorderExpectedQuantity())
                    .preorderEndsAt(preorderInfo.getPreorderEndsAt())
                    .build();
        }

        return productPreorderDto;
    }

}
