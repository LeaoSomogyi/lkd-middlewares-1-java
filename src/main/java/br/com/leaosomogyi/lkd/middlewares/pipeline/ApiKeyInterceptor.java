package br.com.leaosomogyi.lkd.middlewares.pipeline;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Peça 3 do pipeline: API Key nos métodos de escrita (POST/PUT/DELETE).
 * <p>
 * É um {@link HandlerInterceptor}: roda DENTRO do DispatcherServlet, depois que o handler (método do
 * controller) já foi escolhido e antes de ele executar. Registrado em
 * {@link br.com.leaosomogyi.lkd.middlewares.config.WebConfig} para {@code /api/**}.
 * <p>
 * Em vez de escrever o 401 "na mão" no response, o interceptor lança {@link InvalidApiKeyException}.
 * Como a exceção nasce dentro do DispatcherServlet, ela passa pelos HandlerExceptionResolvers e
 * cai no mesmo {@code @RestControllerAdvice} que trata o resto: um único lugar produz ProblemDetail.
 * <p>
 * Equivalente .NET: Action Filter ({@code IAsyncActionFilter}) aplicado nas actions de escrita.
 */
@Component
public class ApiKeyInterceptor implements HandlerInterceptor {

    public static final String HEADER = "X-Api-Key";

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final byte[] expectedKey;

    public ApiKeyInterceptor(@Value("${app.api-key:lkd-demo-key}") String apiKey) {
        this.expectedKey = apiKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String method = request.getMethod();

        if (!WRITE_METHODS.contains(method)) {
            PipelineTrace.add(request, "ApiKeyInterceptor(skipped: " + method + ")");
            return true;
        }

        String provided = request.getHeader(HEADER);
        if (provided == null || provided.isBlank()) {
            PipelineTrace.add(request, "ApiKeyInterceptor(rejected)");
            throw new InvalidApiKeyException("Missing " + HEADER + " header.");
        }

        // Comparação em tempo constante (evita timing attack).
        if (!MessageDigest.isEqual(expectedKey, provided.getBytes(StandardCharsets.UTF_8))) {
            PipelineTrace.add(request, "ApiKeyInterceptor(rejected)");
            throw new InvalidApiKeyException("Invalid " + HEADER + " header.");
        }

        PipelineTrace.add(request, "ApiKeyInterceptor(ok)");
        return true;
    }
}
