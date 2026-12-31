package ru.erdc.isup.supportbot.ai.model.record;

/**
 * Structured output однократной генерации обращения.
 * @param data Заголовок и описание обращения.
 * @param chatModel Фактическая или настроенная chat-модель.
 */
public record DraftResult(RequestData data, String chatModel) {
}
