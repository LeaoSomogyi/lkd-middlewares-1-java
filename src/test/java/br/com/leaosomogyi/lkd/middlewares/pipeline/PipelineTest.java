package br.com.leaosomogyi.lkd.middlewares.pipeline;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import br.com.leaosomogyi.lkd.middlewares.config.WebConfig;
import br.com.leaosomogyi.lkd.middlewares.dto.ProductRequest;
import br.com.leaosomogyi.lkd.middlewares.service.ProductService;

/**
 * Testes do pipeline com {@code @WebMvcTest} (slice só da camada web: Filters, Interceptors,
 * ControllerAdvice e Controllers). Nada de Mongo: o {@link ProductService} é um mock.
 * <p>
 * O MockMvc aplica os Servlet Filters do contexto na mesma ordem do app real, então dá para testar
 * a cadeia inteira sem subir o Tomcat.
 */
@WebMvcTest
@Import(WebConfig.class)
class PipelineTest {

    private static final String UUID_REGEX =
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ProductService productService;

    // ------------------------------------------------------------------ 1. Correlation Id

    @Test
    void generatesCorrelationIdWhenHeaderIsMissing() throws Exception {
        mvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(header().string(CorrelationIdFilter.HEADER, matchesPattern(UUID_REGEX)));
    }

    @Test
    void propagatesIncomingCorrelationId() throws Exception {
        mvc.perform(get("/api/pipeline/trace").header(CorrelationIdFilter.HEADER, "lkd-test-123"))
                .andExpect(status().isOk())
                .andExpect(header().string(CorrelationIdFilter.HEADER, "lkd-test-123"))
                .andExpect(jsonPath("$.correlationId").value("lkd-test-123"));
    }

    @Test
    void replacesUnsafeCorrelationId() throws Exception {
        mvc.perform(get("/health").header(CorrelationIdFilter.HEADER, "bad value\nwith newline"))
                .andExpect(header().string(CorrelationIdFilter.HEADER, matchesPattern(UUID_REGEX)));
    }

    // ------------------------------------------------------------------ 2. Timing

    @Test
    void addsElapsedHeaderEvenAfterTheBodyWasWritten() throws Exception {
        mvc.perform(get("/api/pipeline/trace"))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestTimingFilter.HEADER, matchesPattern("^\\d+\\.\\d{2}$")));
    }

    // ------------------------------------------------------------------ 3. API Key

    @Test
    void postWithoutApiKeyReturns401ProblemDetail() throws Exception {
        mvc.perform(post("/api/products")
                        .header(CorrelationIdFilter.HEADER, "no-key-test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Teclado","sku":"KB-001","price":199.90,"stock":10}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.type").value("https://tools.ietf.org/html/rfc9110#section-15.5.2"))
                .andExpect(jsonPath("$.instance").value("/api/products"))
                .andExpect(jsonPath("$.correlationId").value("no-key-test"));

        verify(productService, never()).create(any(ProductRequest.class));
    }

    @Test
    void postWithWrongApiKeyReturns401() throws Exception {
        mvc.perform(post("/api/products")
                        .header(ApiKeyInterceptor.HEADER, "wrong-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Teclado","sku":"KB-001","price":199.90,"stock":10}
                                """))
                .andExpect(status().isUnauthorized());

        verify(productService, never()).create(any(ProductRequest.class));
    }

    // ------------------------------------------------------------------ 4. Exceptions -> ProblemDetail

    @Test
    void unhandledExceptionBecomes500ProblemDetailWithoutLeakingDetails() throws Exception {
        mvc.perform(get("/api/pipeline/boom").header(CorrelationIdFilter.HEADER, "boom-test"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.type").value("https://tools.ietf.org/html/rfc9110#section-15.6.1"))
                .andExpect(jsonPath("$.instance").value("/api/pipeline/boom"))
                .andExpect(jsonPath("$.correlationId").value("boom-test"))
                .andExpect(jsonPath("$.detail", not(containsString("Boom"))))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.exception").doesNotExist());
    }

    // ------------------------------------------------------------------ Ordem do pipeline

    @Test
    void traceShowsTheExecutionOrder() throws Exception {
        mvc.perform(get("/api/pipeline/trace"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stack").value("spring-boot-4"))
                .andExpect(jsonPath("$.steps", contains(
                        "CorrelationIdFilter",
                        "RequestTimingFilter",
                        "DispatcherServlet",
                        "ApiKeyInterceptor(skipped: GET)",
                        "PipelineController.trace")));
    }
}
