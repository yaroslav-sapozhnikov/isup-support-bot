package ru.erdc.isup.supportbot.knowledge.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Список неизменяемых документов корпуса. */
@Schema(description = "Список документов корпуса")
public record KnowledgeDocumentListReadDto(
        @Schema(description = "Документы по documentId") List<KnowledgeDocumentReadDto> documents) {
}
