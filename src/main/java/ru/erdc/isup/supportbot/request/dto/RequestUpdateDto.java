package ru.erdc.isup.supportbot.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Полная ручная редакция обращения.
 * @param revision Ожидаемая текущая редакция.
 * @param title Заголовок; null и blank допускаются до подтверждения.
 * @param description Описание в Markdown; null и blank допускаются до подтверждения.
 */
@Schema(description = "Полная редакция обращения")
public record RequestUpdateDto(
        @NotNull @Positive Integer revision,
        @Size(max = 200) String title,
        @Size(max = 20000) String description) {
}
