package ru.erdc.isup.supportbot.ai.model.record;

/**
 * Содержимое обращения без регистрационных метаданных.
 * @param title Краткий заголовок.
 * @param description Описание в ограниченном Markdown.
 */
public record RequestData(String title, String description) {
}
