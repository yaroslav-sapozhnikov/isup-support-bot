package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * Оценка BOT-ответа и время её создания и изменения.
 * @param messageId Идентификатор сообщения.
 * @param rating Оценка ответа.
 * @param comment Комментарий оценки.
 * @param createdAt Время создания сущности.
 * @param updatedAt Время последнего изменения сущности.
 */
@Schema(description = "Сохранённая оценка текущего пользователя")
public record FeedbackReadDto(
        UUID messageId,
        int rating,
        String comment,
        Instant createdAt,
        Instant updatedAt) {
}
