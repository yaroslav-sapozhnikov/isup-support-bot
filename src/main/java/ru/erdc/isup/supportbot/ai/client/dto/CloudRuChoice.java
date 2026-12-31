package ru.erdc.isup.supportbot.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;

/** Вариант chat completion. */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Вариант chat completion")
public record CloudRuChoice(
        @Schema(description = "Индекс варианта") int index,
        @Schema(description = "Сообщение модели") CloudRuMessage message) {
}
