package ru.erdc.isup.supportbot.ai.client.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Запрос подсчёта токенов Cloud. */
@Schema(description = "Запрос tokenize")
public record CloudRuTokenizeRequest(
        @Schema(description = "Модель") String model,
        @Schema(description = "Входной текст") String prompt) {
}
