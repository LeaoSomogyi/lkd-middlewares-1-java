package br.com.leaosomogyi.lkd.middlewares.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Health "simples", para paridade com o repo .NET ({@code GET /health -> {"status":"UP"}}).
 * O health completo do Actuator continua em {@code /actuator/health} (inclui o ping no Mongo).
 */
@RestController
public class HealthController {

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }
}
