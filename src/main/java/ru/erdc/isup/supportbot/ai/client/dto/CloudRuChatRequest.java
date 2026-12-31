package ru.erdc.isup.supportbot.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Запрос chat completion к Cloud. */
@Schema(description = "Запрос chat completion")
public record CloudRuChatRequest(
        @Schema(description = "Модель") String model,
        @Schema(description = "Температура") double temperature,
        @Schema(description = "Сообщения") List<CloudRuMessage> messages,
        @JsonProperty("response_format") @Schema(description = "Формат ответа") CloudRuResponseFormat responseFormat) {
}
