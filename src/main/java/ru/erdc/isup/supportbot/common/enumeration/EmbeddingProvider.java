package ru.erdc.isup.supportbot.common.enumeration;

/** Происхождение векторов версии базы знаний. */
public enum EmbeddingProvider {
    /** Исторические векторы test-only имитатора. */
    STUB,
    /** Исторические векторы GigaChat через gpt2giga. */
    GIGACHAT,
    /** Векторы Cloud.ru Foundation Models. */
    CLOUD_RU
}
