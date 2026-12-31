package ru.erdc.isup.supportbot.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;

/** Сообщение в chat-запросе или ответе Cloud. */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Сообщение chat completion")
public record CloudRuMessage(
        @Schema(description = "Роль автора") String role,
        @Schema(description = "Текст сообщения") String content) {
}
