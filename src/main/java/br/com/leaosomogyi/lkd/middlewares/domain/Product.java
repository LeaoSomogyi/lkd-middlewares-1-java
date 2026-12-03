package br.com.leaosomogyi.lkd.middlewares.domain;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

/**
 * Documento da coleção {@code products} (banco {@code lkd}).
 * <p>
 * Formato no Mongo (idêntico ao do repo .NET):
 * <pre>
 * { _id: ObjectId, name: string, sku: string, price: decimal128, stock: int32, createdAt: date (UTC) }
 * </pre>
 * O {@code _class} que o Spring Data gravaria por padrão é desligado em
 * {@link br.com.leaosomogyi.lkd.middlewares.config.MongoConfig}.
 */
@Document(collection = "products")
public class Product {

    /** String com 24 hex: o Spring Data converte para ObjectId no Mongo. */
    @Id
    private String id;

    private String name;

    private String sku;

    /** Sem o targetType, o BigDecimal poderia ser gravado como string. */
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal price;

    /** int primitivo -> int32 no BSON. */
    private int stock;

    /** Instant -> BSON date (sempre UTC, precisão de milissegundos). */
    private Instant createdAt;

    public Product() {
    }

    public Product(String name, String sku, BigDecimal price, int stock, Instant createdAt) {
        this.name = name;
        this.sku = sku;
        this.price = price;
        this.stock = stock;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public int getStock() {
        return stock;
    }

    public void setStock(int stock) {
        this.stock = stock;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
