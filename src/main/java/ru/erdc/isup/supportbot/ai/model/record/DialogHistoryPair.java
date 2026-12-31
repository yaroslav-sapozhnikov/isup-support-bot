package ru.erdc.isup.supportbot.ai.model.record;


/**
 * Завершённая пара USER → BOT в истории диалога.
 * @param userText Текст пользователя.
 * @param botText Текст бота.
 */
public record DialogHistoryPair(String userText, String botText) {
}
