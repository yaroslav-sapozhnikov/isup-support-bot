package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Данные первого сообщения и ключа идемпотентного создания диалога. */
@Schema(description = "DTO создания диалога с первым сообщением")
public record DialogCreateDto(
        @NotNull
        @Schema(description = "Ключ создания диалога и его повторов",
                example = "10000000-0000-4000-8000-000000000001")
        UUID requestId,
        @NotBlank
        @Size(max = 4000)
        @Schema(description = "Текст первого сообщения; сохраняется после trim", example = "Как заполнить отчёт?")
        String text) {
    public DialogCreateDto {
        text = text == null ? null : text.trim();
    }
}
