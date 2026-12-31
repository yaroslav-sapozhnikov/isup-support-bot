package ru.erdc.isup.supportbot.ai.model.record;

import java.util.List;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;

/**
 * Проверенный ответ генератора с источниками либо причиной отказа.
 * @param action Действие модели или приложения.
 * @param answer Текст ответа пользователю.
 * @param sources Источники ответа.
 * @param refusalReason Безопасная причина отказа.
 * @param chatModel Фактическая или настроенная chat-модель.
 */
public record AnswerResult(
        Action action,
        String answer,
        List<AnswerSource> sources,
        RefusalReason refusalReason,
        String chatModel) {
    /** Защищает список источников от последующих изменений. */
    public AnswerResult {
        sources = sources == null ? null : List.copyOf(sources);
    }
}
