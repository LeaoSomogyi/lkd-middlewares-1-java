package br.com.leaosomogyi.lkd.middlewares.controller;

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import br.com.leaosomogyi.lkd.middlewares.config.WebConfig;
import br.com.leaosomogyi.lkd.middlewares.dto.ProductRequest;
import br.com.leaosomogyi.lkd.middlewares.dto.ProductResponse;
import br.com.leaosomogyi.lkd.middlewares.pipeline.ApiKeyInterceptor;
import br.com.leaosomogyi.lkd.middlewares.service.ProductNotFoundException;
import br.com.leaosomogyi.lkd.middlewares.service.ProductService;

/**
 * Contrato HTTP de /api/products (status, Location, formato JSON e ProblemDetails).
 */
@WebMvcTest
@Import(WebConfig.class)
class ProductControllerTest {

    private static final String API_KEY = "lkd-demo-key";
    private static final String ID = "665f1f77bcf86cd799439011";
    private static final String VALID_BODY = """
            {"name":"Teclado","sku":"KB-001","price":199.90,"stock":10}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ProductService productService;

    private static ProductResponse sample() {
        return new ProductResponse(ID, "Teclado", "KB-001", new BigDecimal("199.90"), 10,
                Instant.parse("2026-12-03T01:00:00Z"));
    }

    @Test
    void listReturns200() throws Exception {
        when(productService.findAll()).thenReturn(List.of(sample()));

        mvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(ID));
    }

    @Test
    void getReturnsTheExpectedJsonShape() throws Exception {
        when(productService.findById(ID)).thenReturn(sample());

        mvc.perform(get("/api/products/{id}", ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID))
                .andExpect(jsonPath("$.name").value("Teclado"))
                .andExpect(jsonPath("$.sku").value("KB-001"))
                .andExpect(jsonPath("$.price").value(199.90))
                .andExpect(jsonPath("$.stock").value(10))
                // Jackson 3: datas em ISO-8601 por padrão (no Jackson 2 era preciso desligar timestamps)
                .andExpect(jsonPath("$.createdAt").value("2026-12-03T01:00:00Z"));
    }

    @Test
    void getUnknownIdReturns404ProblemDetail() throws Exception {
        when(productService.findById(ID)).thenThrow(new ProductNotFoundException(ID));

        mvc.perform(get("/api/products/{id}", ID))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Product not found"))
                .andExpect(jsonPath("$.type").value("https://tools.ietf.org/html/rfc9110#section-15.5.5"))
                .andExpect(jsonPath("$.instance").value("/api/products/" + ID))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void postWithApiKeyReturns201WithLocation() throws Exception {
        when(productService.create(any(ProductRequest.class))).thenReturn(sample());

        mvc.perform(post("/api/products")
                        .header(ApiKeyInterceptor.HEADER, API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/products/" + ID)))
                .andExpect(jsonPath("$.id").value(ID));
    }

    @Test
    void postWithInvalidBodyReturns400WithErrors() throws Exception {
        mvc.perform(post("/api/products")
                        .header(ApiKeyInterceptor.HEADER, API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"","sku":"KB-001","price":0,"stock":-1}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.type").value("https://tools.ietf.org/html/rfc9110#section-15.5.1"))
                .andExpect(jsonPath("$.errors.name[0]").value("name is required"))
                .andExpect(jsonPath("$.errors.price[0]").value("price must be greater than 0"))
                .andExpect(jsonPath("$.errors.stock[0]").value("stock must be greater than or equal to 0"))
                .andExpect(jsonPath("$.errors.sku").doesNotExist())
                .andExpect(jsonPath("$.correlationId").exists());

        verify(productService, never()).create(any(ProductRequest.class));
    }

    @Test
    void putUnknownIdReturns404() throws Exception {
        when(productService.update(eq(ID), any(ProductRequest.class))).thenThrow(new ProductNotFoundException(ID));

        mvc.perform(put("/api/products/{id}", ID)
                        .header(ApiKeyInterceptor.HEADER, API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteReturns204() throws Exception {
        mvc.perform(delete("/api/products/{id}", ID).header(ApiKeyInterceptor.HEADER, API_KEY))
                .andExpect(status().isNoContent());

        verify(productService).delete(ID);
    }

    @Test
    void deleteUnknownIdReturns404() throws Exception {
        doThrow(new ProductNotFoundException(ID)).when(productService).delete(ID);

        mvc.perform(delete("/api/products/{id}", ID).header(ApiKeyInterceptor.HEADER, API_KEY))
                .andExpect(status().isNotFound());
    }

    @Test
    void healthReturnsUp() throws Exception {
        mvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
