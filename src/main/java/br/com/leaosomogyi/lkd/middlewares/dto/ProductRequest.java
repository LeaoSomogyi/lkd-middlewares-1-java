package br.com.leaosomogyi.lkd.middlewares.dto;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Corpo de POST e PUT em /api/products.
 * <p>
 * Tipos "wrapper" (BigDecimal/Integer) de propósito: assim um campo ausente chega como null e cai no
 * {@code @NotNull} (400) em vez de virar 0 silenciosamente.
 */
public record ProductRequest(
        @Schema(example = "Teclado")
        @NotBlank(message = "name is required")
        String name,

        @Schema(example = "KB-001")
        @NotBlank(message = "sku is required")
        String sku,

        @Schema(example = "199.90")
        @NotNull(message = "price is required")
        @Positive(message = "price must be greater than 0")
        BigDecimal price,

        @Schema(example = "10")
        @NotNull(message = "stock is required")
        @PositiveOrZero(message = "stock must be greater than or equal to 0")
        Integer stock) {
}
