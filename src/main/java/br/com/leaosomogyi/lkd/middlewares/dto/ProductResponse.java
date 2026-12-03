package br.com.leaosomogyi.lkd.middlewares.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Representação JSON de um produto:
 * {@code { "id", "name", "sku", "price", "stock", "createdAt" }}.
 * O Jackson 3 (padrão no Boot 4) serializa {@link Instant} como ISO-8601 em UTC ("...Z").
 */
public record ProductResponse(
        String id,
        String name,
        String sku,
        BigDecimal price,
        int stock,
        Instant createdAt) {
}
