package ru.erdc.isup.supportbot.knowledge.model.record;

import java.util.UUID;

/**
 * Вектор, назначенный конкретному сохранённому чанку текущей попытки.
 * @param chunkId Идентификатор фрагмента.
 * @param vector Вектор фрагмента.
 */
public record ChunkEmbedding(UUID chunkId, float[] vector) {
}
