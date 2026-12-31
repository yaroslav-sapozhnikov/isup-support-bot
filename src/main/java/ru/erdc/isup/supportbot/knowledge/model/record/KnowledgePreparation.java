package ru.erdc.isup.supportbot.knowledge.model.record;

import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;

/**
 * Результат регистрации загрузки.
 * @param document Новый или уже активный документ.
 * @param preparationRequired Признак необходимости разбиения и embeddings.
 */
public record KnowledgePreparation(KnowledgeDocument document, boolean preparationRequired) {
}
