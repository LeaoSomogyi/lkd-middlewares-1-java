package br.com.leaosomogyi.lkd.middlewares.pipeline;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Instrumentação apenas para o /api/pipeline/trace (não é uma "peça" de negócio do pipeline).
 * <p>
 * Interceptors só existem dentro do DispatcherServlet. Este é registrado como o PRIMEIRO
 * interceptor, então o momento em que ele roda marca exatamente a fronteira
 * "saí dos Filters do container -> entrei no Spring MVC". Ele anota "DispatcherServlet" no trace.
 * <p>
 * Equivalente .NET: o passo "Routing" do trace do repo irmão.
 */
@Component
public class DispatcherServletTraceInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        PipelineTrace.add(request, "DispatcherServlet");
        return true;
    }
}
