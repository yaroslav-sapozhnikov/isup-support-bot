package ru.erdc.isup.supportbot.knowledge.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import ru.erdc.isup.supportbot.knowledge.enumeration.KnowledgeDocumentStatus;

/** Проверяемый фрагмент ACTIVE или WITHDRAWN документа. */
@Schema(description = "Фрагмент активного или отозванного документа")
public record KnowledgeChunkReadDto(
        @Schema(description = "Идентификатор фрагмента") UUID chunkId,
        @Schema(description = "Идентификатор документа") UUID documentId,
        @Schema(description = "Название документа") String documentTitle,
        @Schema(description = "Путь заголовков") String sectionTitle,
        @Schema(description = "Очищенный текст фрагмента") String content,
        @Schema(description = "Состояние исходного документа") KnowledgeDocumentStatus status) {
}
