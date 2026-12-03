package br.com.leaosomogyi.lkd.middlewares.config;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import br.com.leaosomogyi.lkd.middlewares.pipeline.CorrelationIdFilter;
import br.com.leaosomogyi.lkd.middlewares.pipeline.RequestTimingFilter;
import br.com.leaosomogyi.lkd.middlewares.service.ProductService;

/**
 * Swagger/OpenAPI convivendo com o pipeline. Aqui é {@code @SpringBootTest} (e não {@code @WebMvcTest})
 * porque o slice web não carrega as auto-configurações do springdoc. Não precisa de Mongo no ar: o
 * driver conecta de forma preguiçosa e o {@link ProductService} é um mock.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ProductService productService;

    @Test
    void documentIsPublicAndDescribesTheApi() throws Exception {
        mvc.perform(get("/openapi/v1.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("lkd-middlewares-1-java"))
                .andExpect(jsonPath("$.info.version").value("v1"))
                .andExpect(jsonPath("$.info.description",
                        containsString("https://github.com/LeaoSomogyi/lkd-middlewares-1-net")))
                .andExpect(jsonPath("$.components.securitySchemes.ApiKey.type").value("apiKey"))
                .andExpect(jsonPath("$.components.securitySchemes.ApiKey.in").value("header"))
                .andExpect(jsonPath("$.components.securitySchemes.ApiKey.name").value("X-Api-Key"))
                .andExpect(jsonPath("$.components.schemas.ProductRequest.properties.name.example").value("Teclado"))
                .andExpect(jsonPath("$.components.schemas.ProductRequest.properties.sku.example").value("KB-001"))
                .andExpect(jsonPath("$.components.schemas.ProductRequest.properties.price.example").value(199.9))
                .andExpect(jsonPath("$.components.schemas.ProductRequest.properties.stock.example").value(10))
                .andExpect(jsonPath("$.paths['/api/products'].post.responses", hasKey("201")))
                .andExpect(jsonPath("$.paths['/api/products'].post.responses", not(hasKey("200"))))
                .andExpect(jsonPath("$.paths['/api/products/{id}'].delete.responses", hasKey("204")))
                .andExpect(jsonPath("$.paths['/api/products/{id}'].delete.responses", not(hasKey("200"))));
    }

    @Test
    void onlyWriteOperationsRequireTheApiKey() throws Exception {
        mvc.perform(get("/openapi/v1.json"))
                .andExpect(jsonPath("$.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/products'].post.security[0]", hasKey("ApiKey")))
                .andExpect(jsonPath("$.paths['/api/products/{id}'].put.security[0]", hasKey("ApiKey")))
                .andExpect(jsonPath("$.paths['/api/products/{id}'].delete.security[0]", hasKey("ApiKey")))
                .andExpect(jsonPath("$.paths['/api/products'].get.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/products/{id}'].get.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/pipeline/trace'].get.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/pipeline/boom'].get.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/health'].get.security").doesNotExist());
    }

    @Test
    void swaggerRedirectsToTheUiWithoutApiKey() throws Exception {
        mvc.perform(get("/swagger"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
    }

    /** Os Filters valem para qualquer URL: o buffer do timing não pode cortar os arquivos da UI. */
    @ParameterizedTest
    @ValueSource(strings = {
            "/swagger-ui/index.html",
            "/swagger-ui/swagger-ui.css",
            "/swagger-ui/swagger-ui-bundle.js",
            "/swagger-ui/swagger-initializer.js",
            "/openapi/v1.json/swagger-config"})
    void uiAssetsGoThroughTheFiltersIntact(String path) throws Exception {
        var response = mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(header().exists(CorrelationIdFilter.HEADER))
                .andExpect(header().exists(RequestTimingFilter.HEADER))
                .andReturn().getResponse();

        org.assertj.core.api.Assertions.assertThat(response.getContentAsByteArray()).isNotEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/nao-existe", "/swagger-ui/nao-existe.js"})
    void unknownStaticResourceIsStillA404ProblemDetail(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.instance").value(path))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void traceIsNotAffectedBySpringdoc() throws Exception {
        mvc.perform(get("/swagger"));
        mvc.perform(get("/openapi/v1.json"));

        mvc.perform(get("/api/pipeline/trace"))
                .andExpect(jsonPath("$.steps", contains(
                        "CorrelationIdFilter",
                        "RequestTimingFilter",
                        "DispatcherServlet",
                        "ApiKeyInterceptor(skipped: GET)",
                        "PipelineController.trace")));
    }
}
