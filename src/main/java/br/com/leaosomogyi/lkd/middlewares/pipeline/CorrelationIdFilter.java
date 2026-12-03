package br.com.leaosomogyi.lkd.middlewares.pipeline;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Peça 1 do pipeline: Correlation Id.
 * <ul>
 *   <li>Lê {@code X-Correlation-Id}; se ausente (ou suspeito), gera um UUID.</li>
 *   <li>Devolve o mesmo valor no header da resposta (setado ANTES do chain, então nunca chega tarde).</li>
 *   <li>Coloca no MDC do SLF4J/Logback, e todo log da requisição sai com {@code [correlationId]}.</li>
 * </ul>
 * É um Servlet Filter: roda no container (Tomcat), FORA do DispatcherServlet, para qualquer URL.
 * {@code HIGHEST_PRECEDENCE} garante que ele envolva todo o resto.
 * <p>
 * Equivalente .NET: middleware convencional + {@code logger.BeginScope(...)}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";
    public static final String ATTRIBUTE = "correlationId";

    /** Aceita só valores "bem comportados" para não abrir brecha de log injection. */
    private static final Pattern SAFE_VALUE = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String correlationId = resolve(request.getHeader(HEADER));

        PipelineTrace.add(request, "CorrelationIdFilter");
        request.setAttribute(ATTRIBUTE, correlationId);
        response.setHeader(HEADER, correlationId);
        MDC.put(MDC_KEY, correlationId);
        try {
            chain.doFilter(request, response);
        } finally {
            // A thread volta para o pool do Tomcat: sem isso o próximo request herdaria o id.
            MDC.remove(MDC_KEY);
        }
    }

    private static String resolve(String incoming) {
        if (incoming != null && SAFE_VALUE.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString();
    }

    /** Lê o correlation id da requisição atual (atributo), com fallback para o MDC. */
    public static String current(HttpServletRequest request) {
        Object value = request.getAttribute(ATTRIBUTE);
        return value != null ? value.toString() : MDC.get(MDC_KEY);
    }
}
