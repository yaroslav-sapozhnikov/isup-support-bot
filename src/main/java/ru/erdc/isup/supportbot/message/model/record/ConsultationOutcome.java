package ru.erdc.isup.supportbot.message.model.record;

import java.util.List;
import java.util.UUID;
import ru.erdc.isup.supportbot.ai.model.record.ValidatedSource;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;

/**
 * Проверенный результат генератора и фактический снимок документов для сохранения.
 * @param action Действие модели или приложения.
 * @param text Текст сообщения или входной строки.
 * @param refusalReason Безопасная причина отказа.
 * @param sources Источники ответа.
 * @param chatModel Фактическая или настроенная chat-модель.
 */
public record ConsultationOutcome(
        Action action,
        String text,
        RefusalReason refusalReason,
        List<ValidatedSource> sources,
        List<UUID> knowledgeDocumentIds,
        String chatModel) {
    /** Защищает источники и снимок документов от последующих изменений. */
    public ConsultationOutcome {
        sources = List.copyOf(sources);
        knowledgeDocumentIds = List.copyOf(knowledgeDocumentIds);
    }
}
