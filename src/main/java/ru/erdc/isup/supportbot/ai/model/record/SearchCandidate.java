package ru.erdc.isup.supportbot.ai.model.record;

import java.util.UUID;

/**
 * Кандидат точного поиска с рангом и содержимым фрагмента.
 * @param chunkId Идентификатор фрагмента.
 * @param documentId Идентификатор документа.
 * @param rank Ранг фрагмента.
 * @param similarity Косинусное сходство.
 * @param sectionTitle Заголовок раздела.
 * @param content Содержимое ресурса.
 */
public record SearchCandidate(
        UUID chunkId,
        UUID documentId,
        int rank,
        double similarity,
        String sectionTitle,
        String content) {
}
