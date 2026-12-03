package br.com.leaosomogyi.lkd.middlewares.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.leaosomogyi.lkd.middlewares.dto.TraceResponse;
import br.com.leaosomogyi.lkd.middlewares.pipeline.CorrelationIdFilter;
import br.com.leaosomogyi.lkd.middlewares.pipeline.PipelineTrace;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Endpoints didáticos para "enxergar" o pipeline.
 */
@RestController
@RequestMapping("/api/pipeline")
public class PipelineController {

    static final String STACK = "spring-boot-4";

    /**
     * Devolve a ordem em que as peças do pipeline tocaram nesta requisição, por exemplo:
     * {@code ["CorrelationIdFilter", "RequestTimingFilter", "DispatcherServlet",
     * "ApiKeyInterceptor(skipped: GET)", "PipelineController.trace"]}.
     */
    @GetMapping("/trace")
    public TraceResponse trace(HttpServletRequest request) {
        PipelineTrace.add(request, "PipelineController.trace");
        return new TraceResponse(
                CorrelationIdFilter.current(request),
                STACK,
                List.copyOf(PipelineTrace.steps(request)));
    }

    /** Lança uma exceção não tratada: o GlobalExceptionHandler deve devolver 500 ProblemDetail. */
    @GetMapping("/boom")
    public void boom() {
        throw new IllegalStateException("Boom! Unhandled exception thrown on purpose (internal detail that must not leak).");
    }
}
