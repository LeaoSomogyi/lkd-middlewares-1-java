package br.com.leaosomogyi.lkd.middlewares.dto;

import java.time.Instant;

import br.com.leaosomogyi.lkd.middlewares.domain.Product;

/**
 * Mapeamento manual entidade <-> DTO. Propositalmente simples: MapStruct vs AutoMapper é assunto de
 * outro post da série.
 */
public final class ProductMapper {

    private ProductMapper() {
    }

    public static Product toNewEntity(ProductRequest request, Instant createdAt) {
        return new Product(request.name(), request.sku(), request.price(), request.stock(), createdAt);
    }

    public static void copyInto(ProductRequest request, Product target) {
        target.setName(request.name());
        target.setSku(request.sku());
        target.setPrice(request.price());
        target.setStock(request.stock());
    }

    public static ProductResponse toResponse(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getSku(),
                product.getPrice(),
                product.getStock(),
                product.getCreatedAt());
    }
}
