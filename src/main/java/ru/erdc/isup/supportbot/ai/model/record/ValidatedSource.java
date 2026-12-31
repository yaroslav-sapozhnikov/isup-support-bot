package ru.erdc.isup.supportbot.ai.model.record;


/**
 * Проверенная дословная цитата из фактически переданного модели кандидата.
 * @param candidate Проверенный кандидат поиска.
 * @param quote Дословная цитата.
 */
public record ValidatedSource(SearchCandidate candidate, String quote) {
}
