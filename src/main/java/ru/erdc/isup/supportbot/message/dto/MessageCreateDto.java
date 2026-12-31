package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Текст нового сообщения существующего диалога. */
@Schema(description = "DTO отправки сообщения")
public record MessageCreateDto(
        @NotBlank
        @Size(max = 4000)
        @Schema(description = "Текст сообщения; сохраняется после trim", example = "Уточните порядок действий")
        String text) {
    public MessageCreateDto {
        text = text == null ? null : text.trim();
    }
}
