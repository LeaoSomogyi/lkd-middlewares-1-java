package br.com.leaosomogyi.lkd.middlewares.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import br.com.leaosomogyi.lkd.middlewares.pipeline.ApiKeyInterceptor;
import br.com.leaosomogyi.lkd.middlewares.pipeline.DispatcherServletTraceInterceptor;

/**
 * Registro dos interceptors do Spring MVC.
 * <p>
 * Ordem completa de uma requisição neste app:
 * <pre>
 * Tomcat
 *  -> CorrelationIdFilter        (@Order HIGHEST_PRECEDENCE)      Servlet Filter
 *  -> RequestTimingFilter        (@Order HIGHEST_PRECEDENCE + 1)  Servlet Filter
 *  -> DispatcherServlet          (Spring MVC começa aqui)
 *      -> DispatcherServletTraceInterceptor  (order 0)  só instrumentação
 *      -> ApiKeyInterceptor                  (order 1)  /api/**
 *      -> Controller
 *      -> @RestControllerAdvice  (se alguma exceção escapar do controller OU dos interceptors)
 * </pre>
 * Os Filters são descobertos sozinhos (são {@code @Component}); já os interceptors precisam ser
 * registrados aqui, com path patterns e ordem explícitos.
 */
@Configuration(proxyBeanMethods = false)
public class WebConfig implements WebMvcConfigurer {

    private final DispatcherServletTraceInterceptor dispatcherServletTraceInterceptor;
    private final ApiKeyInterceptor apiKeyInterceptor;

    public WebConfig(DispatcherServletTraceInterceptor dispatcherServletTraceInterceptor,
                     ApiKeyInterceptor apiKeyInterceptor) {
        this.dispatcherServletTraceInterceptor = dispatcherServletTraceInterceptor;
        this.apiKeyInterceptor = apiKeyInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(dispatcherServletTraceInterceptor)
                .addPathPatterns("/api/**")
                .order(0);

        // O interceptor decide internamente: GET/HEAD/OPTIONS passam, POST/PUT/PATCH/DELETE exigem a chave.
        registry.addInterceptor(apiKeyInterceptor)
                .addPathPatterns("/api/**")
                .order(1);
    }
}
