package ru.erdc.isup.supportbot.ai.model.record;

import ru.erdc.isup.supportbot.common.enumeration.RequestType;

/**
 * Вход однократной генерации обращения по истории диалога.
 * @param systemPrompt Системная инструкция модели.
 * @param context Контекст диалога.
 * @param type Тип обращения.
 */
public record DraftRequest(String systemPrompt, DialogAiContext context, RequestType type) {
}
