package ru.erdc.isup.supportbot.knowledge.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.Mockito;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeDocumentReadDto;
import ru.erdc.isup.supportbot.knowledge.enumeration.KnowledgeDocumentStatus;
import ru.erdc.isup.supportbot.knowledge.mapping.KnowledgeMapper;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeChunkRepository;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeDocumentRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KnowledgeDocumentServiceRaceTest {

    @Test
    void uniqueConstraintRaceIsRetriedAsExistingDocument() {
        KnowledgeDocumentRepository documents = Mockito.mock(KnowledgeDocumentRepository.class);
        KnowledgeChunkRepository chunks = Mockito.mock(KnowledgeChunkRepository.class);
        TransactionTemplate transactionTemplate = Mockito.mock(TransactionTemplate.class);
        Mockito.when(transactionTemplate.execute(Mockito.any())).thenAnswer(invocation ->
                invocation.getArgument(0, TransactionCallback.class).doInTransaction(null));
        KnowledgeDocument existing = new KnowledgeDocument(UUID.randomUUID(), "Инструкция", "# Раздел\n\nТекст",
                "5e577b70fdad2b1adb7841fc68b22510df5c1e0f4e15b126ef6ba1991a9d55", EmbeddingProvider.STUB,
                "Embeddings-2", 1024, "owner", Instant.now());
        ReflectionTestUtils.setField(existing, "status", KnowledgeDocumentStatus.ACTIVE);
        Mockito.when(documents.findLiveByChecksumForUpdate(Mockito.anyString()))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        Mockito.when(documents.saveAndFlush(Mockito.any()))
                .thenThrow(new DataIntegrityViolationException("duplicate checksum"));
        Mockito.when(documents.findById(existing.getId())).thenReturn(Optional.of(existing));
        Mockito.when(chunks.countByDocumentId(existing.getId())).thenReturn(1L);
        ScriptedAiProvider provider = new ScriptedAiProvider();
        KnowledgeDocumentService service = new KnowledgeDocumentService(documents, chunks, new MarkdownChunker(),
                provider, new SupportBotProperties(), Mappers.getMapper(KnowledgeMapper.class), transactionTemplate,
                Clock.fixed(Instant.now(), ZoneOffset.UTC));
        MockMultipartFile file = new MockMultipartFile("file", "instruction.md", "text/markdown",
                "# Раздел\n\nТекст".getBytes(StandardCharsets.UTF_8));

        KnowledgeDocumentReadDto result = service.createDocument("owner", "Инструкция", file);

        assertEquals(existing.getId(), result.documentId());
        assertEquals(0, provider.tokenCountCalls());
        assertEquals(0, provider.embeddingCalls());
        Mockito.verify(documents, Mockito.times(2)).findLiveByChecksumForUpdate(Mockito.anyString());
    }
}
