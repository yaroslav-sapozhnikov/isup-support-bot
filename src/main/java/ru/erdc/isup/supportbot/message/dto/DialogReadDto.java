package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import ru.erdc.isup.supportbot.message.enumeration.DialogStatus;

/**
 * Метаданные диалога и временные точки его жизненного цикла.
 * @param dialogId Идентификатор диалога.
 * @param title Название сущности.
 * @param status Текущее состояние сущности.
 */
@Schema(description = "DTO метаданных диалога")
public record DialogReadDto(
        @Schema(description = "Идентификатор диалога", example = "20000000-0000-4000-8000-000000000001")
        UUID dialogId,
        @Schema(description = "Название по началу первой реплики", example = "Как заполнить отчёт?")
        String title,
        @Schema(description = "Доступность диалога для новых сообщений", example = "ACTIVE")
        DialogStatus status,
        @Schema(description = "Время приёма первой реплики", example = "2026-12-15T10:15:30.100Z")
        Instant startedAt,
        @Schema(description = "Время последнего нового ответа; повторы и закрытие его не меняют",
        example = "2026-12-15T10:15:30.130Z")
        Instant lastActivityAt,
        @Schema(description = "Время первого завершения; null для активного диалога")
        Instant closedAt) {
}
