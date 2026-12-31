package ru.erdc.isup.supportbot.knowledge.enumeration;

/** Состояние неизменяемого документа базы знаний. */
public enum KnowledgeDocumentStatus {
    /** Выполняется разбиение и подготовка embeddings. */
    PREPARING,
    /** Документ доступен для поиска и просмотра источников. */
    ACTIVE,
    /** Документ вручную исключён из поиска, его старые источники доступны. */
    WITHDRAWN,
    /** Подготовка завершилась ошибкой; повтор создаёт новый документ. */
    FAILED
}
