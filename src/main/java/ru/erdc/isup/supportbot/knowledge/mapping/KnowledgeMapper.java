package ru.erdc.isup.supportbot.knowledge.mapping;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeChunkReadDto;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeDocumentReadDto;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeChunk;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;

/** Преобразует документы и фрагменты корпуса в DTO. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface KnowledgeMapper {

    /** Возвращает документ с фактическим числом фрагментов. */
    @Mapping(target = "documentId", source = "source.id")
    @Mapping(target = "chunkCount", source = "chunkCount")
    KnowledgeDocumentReadDto toReadDto(KnowledgeDocument source, long chunkCount);

    /** Возвращает фрагмент с метаданными родительского документа. */
    @Mapping(target = "chunkId", source = "source.id")
    @Mapping(target = "documentId", source = "document.id")
    @Mapping(target = "documentTitle", source = "document.title")
    @Mapping(target = "sectionTitle", source = "source.sectionTitle")
    @Mapping(target = "content", source = "source.content")
    @Mapping(target = "status", source = "document.status")
    KnowledgeChunkReadDto toReadDto(KnowledgeChunk source, KnowledgeDocument document);
}
