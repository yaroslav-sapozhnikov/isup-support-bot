package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Новая оценка BOT-ответа и необязательный комментарий.
 * @param rating Оценка ответа.
 * @param comment Комментарий оценки.
 */
@Schema(description = "Оценка конкретного BOT-ответа")
public record FeedbackUpdateDto(
        @NotNull @Min(1) @Max(5) @Schema(description = "Оценка от 1 до 5") Integer rating,
        @Size(max = 2000) @Schema(description = "Необязательный комментарий") String comment) {
}
