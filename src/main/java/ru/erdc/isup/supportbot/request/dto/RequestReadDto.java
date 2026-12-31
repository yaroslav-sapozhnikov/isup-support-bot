package ru.erdc.isup.supportbot.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.request.enumeration.RequestPriority;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;

/**
 * Черновик либо подтверждённое обращение.
 * @param id Идентификатор записи.
 * @param type Тип обращения.
 * @param status Статус формирования или обработки.
 * @param priority Приоритет.
 * @param dialogId Связанный диалог.
 * @param sourceMessageId Первая USER-реплика сценария.
 * @param revision Номер редакции.
 * @param number Номер после подтверждения.
 * @param createdAt Время создания.
 * @param updatedAt Время последнего изменения.
 * @param confirmedAt Время подтверждения.
 * @param title Заголовок обращения.
 * @param description Описание в ограниченном Markdown.
 * @param reporterKeycloakId Keycloak ID автора обращения.
 */
@Schema(description = "Черновик либо подтверждённое обращение пользователя")
public record RequestReadDto(
        UUID id,
        RequestType type,
        RequestStatus status,
        RequestPriority priority,
        UUID dialogId,
        UUID sourceMessageId,
        int revision,
        String number,
        Instant createdAt,
        Instant updatedAt,
        Instant confirmedAt,
        String title,
        String description,
        String reporterKeycloakId) {
}
