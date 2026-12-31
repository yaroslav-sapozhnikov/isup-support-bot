package ru.erdc.isup.supportbot.knowledge.model.record;

/**
 * Полностью проверенный фрагмент с точным входом и token count embedding-модели.
 * @param chunkIndex Номер фрагмента.
 * @param sectionTitle Заголовок раздела.
 * @param content Содержимое ресурса.
 * @param embeddingText Вход embedding-модели.
 * @param tokenCount Число токенов входа.
 */
public record PreparedChunk(
        int chunkIndex,
        String sectionTitle,
        String content,
        String embeddingText,
        int tokenCount) {
}
