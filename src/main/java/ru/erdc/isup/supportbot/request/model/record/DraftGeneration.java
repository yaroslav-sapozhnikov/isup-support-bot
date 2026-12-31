package ru.erdc.isup.supportbot.request.model.record;

import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;

/**
 * Проверенный результат однократной генерации обращения.
 * @param type Тип обращения.
 * @param action Действие приложения.
 * @param text Сообщение пользователю.
 * @param data Заголовок и описание; null при REFUSE.
 * @param chatModel Фактическая или настроенная chat-модель.
 * @param refusalReason Безопасная причина отказа.
 */
public record DraftGeneration(
        RequestType type,
        Action action,
        String text,
        RequestData data,
        String chatModel,
        RefusalReason refusalReason) {
}
