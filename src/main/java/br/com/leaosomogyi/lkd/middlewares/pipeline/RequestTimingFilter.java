package br.com.leaosomogyi.lkd.middlewares.pipeline;

import java.io.IOException;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Peça 2 do pipeline: logging + tempo de resposta.
 * <p>
 * Mede o tempo do resto da cadeia, loga {@code METHOD PATH -> STATUS em X ms} e devolve o header
 * {@code X-Elapsed-Ms}.
 * <p>
 * <b>A pegadinha:</b> o tempo só é conhecido DEPOIS do controller, mas a essa altura o Jackson já
 * escreveu o corpo e a resposta pode estar "commitada" (headers já enviados ao cliente). Headers
 * setados depois do commit são ignorados em silêncio. A saída aqui é o
 * {@link ContentCachingResponseWrapper}: ele segura o corpo em memória, nós setamos o header e só
 * então {@code copyBodyToResponse()} escreve tudo de verdade.
 * <p>
 * Custo: o corpo inteiro fica em buffer (não use isso em streaming/SSE/downloads grandes).
 * <p>
 * Equivalente .NET: {@code Stopwatch} + {@code Response.OnStarting(...)}, um callback disparado
 * imediatamente antes dos headers saírem, sem precisar bufferizar o corpo.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class RequestTimingFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Elapsed-Ms";

    private static final Logger log = LoggerFactory.getLogger(RequestTimingFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        PipelineTrace.add(request, "RequestTimingFilter");

        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        long start = System.nanoTime();
        boolean failed = false;
        try {
            chain.doFilter(request, wrapper);
        } catch (IOException | ServletException | RuntimeException ex) {
            failed = true;
            throw ex;
        } finally {
            double elapsedMs = (System.nanoTime() - start) / 1_000_000.0;
            String elapsed = String.format(Locale.ROOT, "%.2f", elapsedMs);

            // Ainda não foi nada para o cliente (o corpo está no buffer do wrapper), então dá tempo.
            if (!wrapper.isCommitted()) {
                wrapper.setHeader(HEADER, elapsed);
            }

            int status = failed ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : wrapper.getStatus();
            log.info("{} {} -> {} em {} ms", request.getMethod(), request.getRequestURI(), status, elapsed);

            // Agora sim: escreve o corpo (e o Content-Length) na resposta real.
            wrapper.copyBodyToResponse();
        }
    }
}
