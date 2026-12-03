package br.com.leaosomogyi.lkd.middlewares.dto;

import java.util.List;

/**
 * Resposta de GET /api/pipeline/trace: mostra, na ordem, por quais peças do pipeline a requisição
 * passou até chegar ao controller.
 */
public record TraceResponse(String correlationId, String stack, List<String> steps) {
}
