package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.message.enumeration.AnswerType;
import ru.erdc.isup.supportbot.message.enumeration.MessageAuthor;

/** Сообщение диалога, метаданные ответа, источники и оценка владельца. */
@Schema(description = "DTO сообщения диалога")
public record MessageReadDto(
        @Schema(description = "Идентификатор сообщения", example = "30000000-0000-4000-8000-000000000001")
        UUID id,
        @Schema(description = "Автор реплики", example = "USER")
        MessageAuthor author,
        @Schema(description = "Сохранённый текст реплики", example = "Как заполнить отчёт?")
        String text,
        @Schema(description = "Время приёма USER-реплики или формирования BOT-ответа",
                example = "2026-12-15T10:15:30.100Z")
        Instant createdAt,
        @Schema(description = "Идентификатор USER-вопроса для BOT-ответа; null для USER")
        UUID answerToId,
        @Schema(description = "Тип BOT-ответа; null для USER", example = "AI")
        AnswerType answerType,
        @Schema(description = "Распознанное намерение; null для USER", example = "CONSULTATION")
        Intent intent,
        @Schema(description = "Уверенность классификатора от 0 до 1", example = "0.91")
        BigDecimal confidence,
        @Schema(description = "Фактическое действие после проверок приложения", example = "ANSWER")
        Action action,
        @Schema(description = "Фактическая либо настроенная chat-модель", example = "GigaChat-4-708B-A41B:4.0.17.11")
        String chatModel,
        @Schema(description = "Версия набора промптов", example = "m3-v2")
        String promptBundleVersion,
        @Schema(description = "Снимок документов поиска; пустой массив обозначает ответ без базы знаний")
        List<UUID> knowledgeDocumentIds,
        @Schema(description = "Предметная причина отказа", example = "OUT_OF_SCOPE")
        RefusalReason refusalReason,
        @Schema(description = "Проверенные источники; пустой массив при их отсутствии")
        List<MessageSourceReadDto> sources,
        @Schema(description = "Оценка текущего владельца; null при её отсутствии")
        FeedbackReadDto feedback) {
}
