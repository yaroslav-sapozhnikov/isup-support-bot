package ru.erdc.isup.supportbot.knowledge.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.knowledge.enumeration.KnowledgeDocumentStatus;

/** Плоское представление неизменяемого документа и результата его подготовки. */
@Schema(description = "Неизменяемый документ базы знаний")
public record KnowledgeDocumentReadDto(
        @Schema(description = "Идентификатор документа") UUID documentId,
        @Schema(description = "Название документа") String title,
        @Schema(description = "Состояние документа") KnowledgeDocumentStatus status,
        @Schema(description = "SHA-256 нормализованного Markdown") String checksum,
        @Schema(description = "Происхождение embeddings") EmbeddingProvider embeddingProvider,
        @Schema(description = "Embedding-модель") String embeddingModel,
        @Schema(description = "Размерность векторов", example = "1024") int embeddingDimensions,
        @Schema(description = "Число чанков", example = "1") long chunkCount,
        @Schema(description = "Время загрузки") Instant createdAt,
        @Schema(description = "Время активации") Instant activatedAt,
        @Schema(description = "Время ручного отзыва") Instant withdrawnAt,
        @Schema(description = "Безопасный код ошибки FAILED") String failureCode) {
}
