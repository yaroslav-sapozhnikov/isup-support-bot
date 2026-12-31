package ru.erdc.isup.supportbot.knowledge.mapping;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeChunkReadDto;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeDocumentReadDto;
import ru.erdc.isup.supportbot.knowledge.enumeration.KnowledgeDocumentStatus;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeChunk;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class KnowledgeMapperTest {
    private final KnowledgeMapper mapper = Mappers.getMapper(KnowledgeMapper.class);
    private final Instant createdAt = Instant.parse("2026-12-01T08:00:00Z");
    private final KnowledgeDocument document = new KnowledgeDocument(UUID.randomUUID(), "Документ", "# Документ",
            "0".repeat(64), EmbeddingProvider.CLOUD_RU, "model", 1024, "owner", createdAt);

    @Test
    void mapsDocumentWithExternalChunkCount() {
        KnowledgeDocumentReadDto result = mapper.toReadDto(document, 7);

        assertEquals(document.getId(), result.documentId());
        assertEquals("Документ", result.title());
        assertEquals(KnowledgeDocumentStatus.PREPARING, result.status());
        assertEquals("model", result.embeddingModel());
        assertEquals(1024, result.embeddingDimensions());
        assertEquals(7, result.chunkCount());
        assertEquals(createdAt, result.createdAt());
        assertNull(result.activatedAt());
        assertNull(result.withdrawnAt());
    }

    @Test
    void mapsChunkWithParentMetadata() {
        KnowledgeChunk chunk = new KnowledgeChunk(UUID.randomUUID(), document.getId(), 1, "Раздел",
                "Содержимое", "Содержимое", 2, createdAt);

        KnowledgeChunkReadDto result = mapper.toReadDto(chunk, document);

        assertEquals(chunk.getId(), result.chunkId());
        assertEquals(document.getId(), result.documentId());
        assertEquals("Документ", result.documentTitle());
        assertEquals("Раздел", result.sectionTitle());
        assertEquals("Содержимое", result.content());
        assertEquals(KnowledgeDocumentStatus.PREPARING, result.status());
    }
}
