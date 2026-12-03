package br.com.leaosomogyi.lkd.middlewares.pipeline;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

/**
 * "Diário de bordo" por requisição: cada peça do pipeline anota sua passagem num atributo do
 * request ({@code pipeline.trace}). O GET /api/pipeline/trace devolve essa lista, deixando visível a
 * ordem real de execução.
 * <p>
 * Equivalente .NET: {@code HttpContext.Items["pipeline.trace"]}.
 */
public final class PipelineTrace {

    public static final String ATTRIBUTE = "pipeline.trace";

    private PipelineTrace() {
    }

    public static void add(HttpServletRequest request, String step) {
        steps(request).add(step);
    }

    @SuppressWarnings("unchecked")
    public static List<String> steps(HttpServletRequest request) {
        Object current = request.getAttribute(ATTRIBUTE);
        if (current instanceof List<?> list) {
            return (List<String>) list;
        }
        List<String> created = new ArrayList<>();
        request.setAttribute(ATTRIBUTE, created);
        return created;
    }
}
