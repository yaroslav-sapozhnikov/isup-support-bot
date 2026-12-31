package ru.erdc.isup.supportbot.message.mapping;

import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeChunk;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;
import ru.erdc.isup.supportbot.message.dto.FeedbackReadDto;
import ru.erdc.isup.supportbot.message.dto.MessageReadDto;
import ru.erdc.isup.supportbot.message.dto.MessageSourceReadDto;
import ru.erdc.isup.supportbot.message.model.Message;
import ru.erdc.isup.supportbot.message.model.MessageSource;

/** Преобразует сообщения и проверенные источники в DTO. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface MessageMapper {
    /** Возвращает сообщение с источниками и оценкой владельца. */
    @Mapping(target = "createdAt", source = "source.createdAt")
    @Mapping(target = "sources", source = "sources")
    @Mapping(target = "feedback", source = "feedback")
    MessageReadDto toReadDto(Message source, List<MessageSourceReadDto> sources, FeedbackReadDto feedback);

    /** Возвращает источник с метаданными связанных документа и фрагмента. */
    @Mapping(target = "chunkId", source = "source.chunkId")
    @Mapping(target = "rank", source = "source.rank")
    @Mapping(target = "similarity", source = "source.similarity")
    @Mapping(target = "quote", source = "source.quote")
    @Mapping(target = "documentId", source = "document.id")
    @Mapping(target = "documentTitle", source = "document.title")
    @Mapping(target = "sectionTitle", source = "chunk.sectionTitle")
    MessageSourceReadDto toReadDto(MessageSource source, KnowledgeDocument document, KnowledgeChunk chunk);
}
