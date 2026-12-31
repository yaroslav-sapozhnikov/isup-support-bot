package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;

/**
 * Диалог, завершённые пары сообщений и необязательное обращение.
 * @param request Единственное обращение диалога либо {@code null}.
 */
@Schema(description = "DTO диалога с историей сообщений и связанными записями")
public record DialogDetailsReadDto(
        @Schema(description = "Метаданные диалога")
        DialogReadDto dialog,
        @Schema(description = "История в смежных парах USER → BOT")
        List<MessageReadDto> messages,
        @Schema(description = "Обращение этого диалога; null, если обращение не создавалось", nullable = true)
        RequestReadDto request) {
}
