package ru.erdc.isup.supportbot.knowledge.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.exception.KnowledgeOperationException;
import ru.erdc.isup.supportbot.common.exception.KnowledgeValidationException;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeDocumentReadDto;
import ru.erdc.isup.supportbot.knowledge.enumeration.KnowledgeDocumentStatus;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeChunk;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;
import ru.erdc.isup.supportbot.knowledge.model.record.ChunkEmbedding;
import ru.erdc.isup.supportbot.knowledge.model.record.PreparedChunk;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeChunkRepository;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeDocumentRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Загрузка и жизненный цикл неизменяемых документов")
class KnowledgeDocumentServiceTest extends AbstractIntegrationTest {
    private static final String ACTOR = "10000000-0000-4000-8000-000000000010";
    private static final String MARKDOWN_V1 = "# Отчёты\n\nЗаполните отчёт до пятого рабочего дня.";
    private static final String MARKDOWN_V2 = "# Отчёты\n\nЗаполните отчёт до третьего рабочего дня.";

    @Autowired private KnowledgeDocumentService service;
    @Autowired private KnowledgeDocumentRepository documents;
    @Autowired private KnowledgeChunkRepository chunks;
    @Autowired private ScriptedAiProvider provider;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM support_bot.message_source");
        jdbc.update("DELETE FROM support_bot.knowledge_chunk");
        jdbc.update("DELETE FROM support_bot.knowledge_document");
        provider.reset();
    }

    @Test
    void jpaAuditingPopulatesBaseEntityTimestamps() {
        KnowledgeDocument document = new KnowledgeDocument(UUID.randomUUID(), "Документ", MARKDOWN_V1,
                "0".repeat(64), EmbeddingProvider.STUB, "Embeddings-2", 1024, ACTOR, null);

        KnowledgeDocument stored = documents.saveAndFlush(document);

        assertNotNull(stored.getCreatedAt());
        assertNotNull(stored.getUpdatedAt());
    }

    @Test
    void activeChecksumReplayReturnsSameDocumentWithoutAi() {
        KnowledgeDocumentReadDto first = service.createDocument(ACTOR, "  Инструкция  ", file(MARKDOWN_V1));
        int tokenCalls = provider.tokenCountCalls();
        int embeddingCalls = provider.embeddingCalls();

        KnowledgeDocumentReadDto replay = service.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1));

        assertEquals(first.documentId(), replay.documentId());
        assertEquals(KnowledgeDocumentStatus.ACTIVE, first.status());
        assertEquals(1024, first.embeddingDimensions());
        assertEquals(tokenCalls, provider.tokenCountCalls());
        assertEquals(embeddingCalls, provider.embeddingCalls());
        KnowledgeOperationException conflict = assertThrows(KnowledgeOperationException.class,
                () -> service.createDocument(ACTOR, "Другое название", file(MARKDOWN_V1)));
        assertEquals("KNOWLEDGE_CONTENT_CONFLICT", conflict.code().name());
    }

    @Test
    void preparingDocumentConflictsAndManualWithdrawalBlocksLateWrites() {
        UUID id = UUID.randomUUID();
        documents.saveAndFlush(new KnowledgeDocument(id, "Инструкция", MARKDOWN_V1, checksum(MARKDOWN_V1),
                EmbeddingProvider.STUB, "Embeddings-2", 1024, ACTOR, null));

        KnowledgeOperationException conflict = assertThrows(KnowledgeOperationException.class,
                () -> service.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1)));
        assertEquals("KNOWLEDGE_PREPARATION_IN_PROGRESS", conflict.code().name());

        KnowledgeDocumentReadDto withdrawn = service.withdrawDocument(id);
        assertEquals(KnowledgeDocumentStatus.WITHDRAWN, withdrawn.status());
        assertNotNull(withdrawn.withdrawnAt());
        assertEquals(withdrawn.withdrawnAt(), service.withdrawDocument(id).withdrawnAt());
        assertThrows(KnowledgeOperationException.class, () -> service.saveChunks(id, List.of(
                new PreparedChunk(0, "Раздел", "Поздний текст", "Раздел\n\nПоздний текст", 10))));
        assertThrows(KnowledgeOperationException.class, () -> service.saveEmbeddings(id,
                List.of(new ChunkEmbedding(UUID.randomUUID(), vector(1, 0)))));
        assertThrows(KnowledgeOperationException.class, () -> service.activate(id));
        service.fail(id, "LATE_FAILURE");
        assertEquals(KnowledgeDocumentStatus.WITHDRAWN, documents.findById(id).orElseThrow().getStatus());
        assertEquals(0, chunks.countByDocumentId(id));
    }

    @Test
    void concurrentIdenticalUploadsLeaveOneLiveDocument() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Object> upload = () -> {
                start.await();
                try {
                    return service.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1));
                } catch (KnowledgeOperationException exception) {
                    return exception;
                }
            };
            Future<Object> first = executor.submit(upload);
            Future<Object> second = executor.submit(upload);
            start.countDown();
            Object firstResult = first.get(20, TimeUnit.SECONDS);
            Object secondResult = second.get(20, TimeUnit.SECONDS);

            assertEquals(1, documents.count());
            assertEquals(1, documents.findActiveDocumentIds("STUB", "Embeddings-2").size());
            if (firstResult instanceof KnowledgeDocumentReadDto firstDto
                    && secondResult instanceof KnowledgeDocumentReadDto secondDto) {
                assertEquals(firstDto.documentId(), secondDto.documentId());
            } else {
                KnowledgeOperationException conflict = (KnowledgeOperationException) Stream.of(firstResult, secondResult)
                        .filter(KnowledgeOperationException.class::isInstance).findFirst().orElseThrow();
                assertEquals("KNOWLEDGE_PREPARATION_IN_PROGRESS", conflict.code().name());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void failedDocumentCanBeWithdrawnWithoutConstraintViolation() {
        provider.scriptEmbeddingError(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        assertThrows(ProviderException.class, () -> service.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1)));
        KnowledgeDocument failed = documents.findAll().getFirst();

        KnowledgeDocumentReadDto withdrawn = service.withdrawDocument(failed.getId());

        assertEquals(KnowledgeDocumentStatus.WITHDRAWN, withdrawn.status());
        assertNotNull(withdrawn.withdrawnAt());
        assertEquals(withdrawn.withdrawnAt(), service.withdrawDocument(failed.getId()).withdrawnAt());
    }

    @Test
    void failedAndWithdrawnUploadsCreateNewDocumentIds() {
        provider.scriptEmbeddingError(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        assertThrows(ProviderException.class, () -> service.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1)));
        KnowledgeDocument failed = documents.findAll().getFirst();
        assertEquals(KnowledgeDocumentStatus.FAILED, failed.getStatus());

        provider.reset();
        KnowledgeDocumentReadDto afterFailure = service.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1));
        assertNotEquals(failed.getId(), afterFailure.documentId());

        service.withdrawDocument(afterFailure.documentId());
        KnowledgeDocumentReadDto afterWithdrawal = service.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1));
        assertNotEquals(afterFailure.documentId(), afterWithdrawal.documentId());
        assertEquals(KnowledgeDocumentStatus.ACTIVE, afterWithdrawal.status());
    }

    @Test
    void withdrawnDocumentLeavesSourcesReadableButIsExcludedFromSearch() {
        KnowledgeDocumentReadDto document = service.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1));
        KnowledgeChunk chunk = chunks.findByDocumentIdOrderByChunkIndex(document.documentId()).getFirst();

        service.withdrawDocument(document.documentId());

        assertEquals(document.documentId(), service.readChunk(chunk.getId()).documentId());
        assertEquals(KnowledgeDocumentStatus.WITHDRAWN, service.readChunk(chunk.getId()).status());
    }

    @Test
    void emptyAndPartiallyEmbeddedChunksCannotActivate() {
        KnowledgeDocument empty = documents.saveAndFlush(new KnowledgeDocument(UUID.randomUUID(), "Пустой",
                MARKDOWN_V1, "1".repeat(64), EmbeddingProvider.STUB, "Embeddings-2", 1024, ACTOR, null));
        KnowledgeDocument partial = documents.saveAndFlush(new KnowledgeDocument(UUID.randomUUID(), "Частичный",
                MARKDOWN_V1, "2".repeat(64), EmbeddingProvider.STUB, "Embeddings-2", 1024, ACTOR, null));
        service.saveChunks(partial.getId(), List.of(
                new PreparedChunk(0, "Раздел", "Текст", "Раздел\n\nТекст", 10)));

        assertThrows(ProviderException.class, () -> service.activate(empty.getId()));
        assertThrows(ProviderException.class, () -> service.activate(partial.getId()));

        assertEquals(KnowledgeDocumentStatus.PREPARING, documents.findById(empty.getId()).orElseThrow().getStatus());
        assertEquals(KnowledgeDocumentStatus.PREPARING, documents.findById(partial.getId()).orElseThrow().getStatus());
    }

    @Test
    void invalidVectorFailsWithoutActivation() {
        provider.scriptEmbeddings(List.of(new float[2]));

        assertThrows(ProviderException.class, () -> service.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V2)));

        KnowledgeDocument failed = documents.findAll().getFirst();
        assertEquals(KnowledgeDocumentStatus.FAILED, failed.getStatus());
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.knowledge_chunk WHERE document_id = ? AND embedding IS NOT NULL",
                Integer.class, failed.getId()));
    }

    @Test
    void embeddingBatchesAreLimitedToSixteen() {
        StringBuilder markdown = new StringBuilder();
        for (int index = 0; index < 33; index++) {
            markdown.append("# Раздел ").append(index).append("\n\nТекст\n\n");
        }

        KnowledgeDocumentReadDto result = service.createDocument(ACTOR, "Инструкция", file(markdown.toString()));

        assertEquals(33, result.chunkCount());
        assertEquals(3, provider.embeddingCalls());
    }

    @Test
    void uploadValidationRunsBeforeProvider() {
        assertValidation("txt", "Текст".getBytes(StandardCharsets.UTF_8), "Инструкция");
        assertValidation("md", new byte[]{(byte) 0xC3, (byte) 0x28}, "Инструкция");
        assertValidation("md", new byte[0], "Инструкция");
        assertValidation("md", new byte[1024 * 1024 + 1], "Инструкция");
        assertValidation("md", MARKDOWN_V1.getBytes(StandardCharsets.UTF_8), "я".repeat(201));
        assertEquals(0, provider.tokenCountCalls());
        assertEquals(0, provider.embeddingCalls());
    }

    private float[] vector(float first, float second) {
        float[] vector = new float[1024];
        vector[0] = first;
        vector[1] = second;
        return vector;
    }

    private void assertValidation(String extension, byte[] content, String title) {
        MockMultipartFile file = new MockMultipartFile("file", "instruction." + extension, "text/markdown", content);
        KnowledgeValidationException exception = assertThrows(KnowledgeValidationException.class,
                () -> service.createDocument(ACTOR, title, file));
        assertEquals("VALIDATION_ERROR", exception.code().name());
    }

    private MockMultipartFile file(String markdown) {
        return new MockMultipartFile("file", "instruction.md", "text/markdown",
                markdown.getBytes(StandardCharsets.UTF_8));
    }

    private String checksum(String markdown) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(markdown.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
