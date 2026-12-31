package ru.erdc.isup.supportbot.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Подтверждение конкретной редакции обращения.
 * @param revision Номер подтверждаемой редакции.
 */
@Schema(description = "Явное подтверждение последней прочитанной редакции")
public record RequestConfirmDto(
        @NotNull @Positive @Schema(description = "Подтверждаемая редакция") Integer revision) {
}
