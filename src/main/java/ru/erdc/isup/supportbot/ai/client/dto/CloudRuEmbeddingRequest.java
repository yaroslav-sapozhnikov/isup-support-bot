package ru.erdc.isup.supportbot.ai.client.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Запрос пакета embeddings. */
@Schema(description = "Запрос embeddings")
public record CloudRuEmbeddingRequest(
        @Schema(description = "Модель") String model,
        @Schema(description = "Входные тексты") List<String> input) {
}
