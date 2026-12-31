package ru.erdc.isup.supportbot.ai.model.record;


/**
 * Вход классификации намерения и состояния диалога.
 * @param systemPrompt Системная инструкция модели.
 * @param context Контекст диалога или вызова.
 */
public record ClassificationRequest(String systemPrompt, DialogAiContext context) {
}
