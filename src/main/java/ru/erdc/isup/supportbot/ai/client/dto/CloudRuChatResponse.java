package ru.erdc.isup.supportbot.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Ответ chat completion Cloud. */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Ответ chat completion")
public record CloudRuChatResponse(
        @Schema(description = "Фактическая модель") String model,
        @Schema(description = "Варианты ответа") List<CloudRuChoice> choices) {
}
