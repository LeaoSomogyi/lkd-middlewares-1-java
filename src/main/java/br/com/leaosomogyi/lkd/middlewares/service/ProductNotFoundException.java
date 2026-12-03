package br.com.leaosomogyi.lkd.middlewares.service;

/**
 * Lançada quando o produto não existe (ou o id nem é um ObjectId válido).
 * Traduzida para 404 ProblemDetail pelo GlobalExceptionHandler.
 */
public class ProductNotFoundException extends RuntimeException {

    private final String productId;

    public ProductNotFoundException(String productId) {
        super("Product '" + productId + "' was not found.");
        this.productId = productId;
    }

    public String getProductId() {
        return productId;
    }
}
