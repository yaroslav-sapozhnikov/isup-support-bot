package ru.erdc.isup.supportbot.knowledge.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.AnswerRequest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationRequest;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DraftRequest;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.ProviderDescriptor;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeDocumentReadDto;
import ru.erdc.isup.supportbot.knowledge.mapping.KnowledgeMapper;
import ru.erdc.isup.supportbot.knowledge.model.record.KnowledgeSearchResult;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeChunkRepository;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeDocumentRepository;
import ru.erdc.isup.supportbot.knowledge.repository.projection.KnowledgeChunkStatisticsProjection;
import ru.erdc.isup.supportbot.knowledge.repository.projection.KnowledgeSearchCandidateProjection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Поиск по активным документам базы знаний")
class KnowledgeSearchServiceTest extends AbstractIntegrationTest {
    private static final String ACTOR = "10000000-0000-4000-8000-000000000010";
    private static final String MARKDOWN_V1 = "# Отчёты\n\nЗаполните отчёт до пятого рабочего дня.";

    @Autowired private KnowledgeDocumentService documentService;
    @Autowired private KnowledgeSearchService service;
    @Autowired private KnowledgeMapper knowledgeMapper;
    @Autowired private KnowledgeDocumentRepository documents;
    @Autowired private KnowledgeChunkRepository chunks;
    @Autowired private ScriptedAiProvider provider;
    @Autowired private SupportBotProperties properties;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM support_bot.message_source");
        jdbc.update("DELETE FROM support_bot.knowledge_chunk");
        jdbc.update("DELETE FROM support_bot.knowledge_document");
        provider.reset();
    }

    @Test
    void defaultSimilarityThresholdMatchesMeasuredCorpusBoundary() {
        assertEquals(0.60, properties.getKnowledge().getSimilarityThreshold());
    }

    @Test
    void exactCosineSearchRanksKnownVectors() {
        provider.scriptEmbeddings(List.of(vector(1, 0), vector(0.9f, (float) Math.sqrt(0.19)), vector(0, 1)));
        KnowledgeDocumentReadDto document = documentService.createDocument(ACTOR, "Инструкция",
                file("# Первый\n\nТекст 1\n\n# Второй\n\nТекст 2\n\n# Третий\n\nТекст 3"));
        provider.scriptEmbeddings(List.of(vector(1, 0)));

        KnowledgeSearchResult result = service.search("срок отчёта", Duration.ofSeconds(2));

        assertEquals(List.of(document.documentId()), result.snapshotDocumentIds());
        assertEquals(2, result.candidates().size());
        assertEquals(1.0, result.candidates().get(0).similarity(), 0.0001);
        assertEquals(0.9, result.candidates().get(1).similarity(), 0.0001);
        assertEquals(document.documentId(), result.candidates().get(0).documentId());

        KnowledgeChunkStatisticsProjection statistics = chunks.getStatistics(document.documentId());
        assertEquals(3, statistics.getTotal());
        assertEquals(3, statistics.getEmbedded());
        assertEquals(3, statistics.getDistinctIndexes());
        assertEquals(0, statistics.getMinIndex());
        assertEquals(2, statistics.getMaxIndex());
        assertTrue(statistics.getValid());

        List<KnowledgeSearchCandidateProjection> rows = chunks.exactSearch(List.of(document.documentId()),
                EmbeddingVectors.toPgVector(vector(1, 0)), 0.65, 5);
        assertEquals(2, rows.size());
        assertEquals(1.0, rows.get(0).getSimilarity(), 0.0001);
        assertEquals(0.9, rows.get(1).getSimilarity(), 0.0001);
    }

    @Test
    void exactSearchCombinesDocumentsAppliesTopKAndIncludesThresholdBoundary() {
        provider.scriptEmbeddings(List.of(vector(1, 0), vector(0.9f, (float) Math.sqrt(0.19)),
                vector(0.8f, 0.6f), vector(0.65f, (float) Math.sqrt(1 - 0.65f * 0.65f))));
        KnowledgeDocumentReadDto first = documentService.createDocument(ACTOR, "Первая инструкция",
                file("# A\n\nТекст A\n\n# B\n\nТекст B\n\n# C\n\nТекст C\n\n# G\n\nТекст G"));
        provider.scriptEmbeddings(List.of(vector(0.85f, (float) Math.sqrt(0.2775)),
                vector(0.75f, (float) Math.sqrt(0.4375)), vector(0.7f, (float) Math.sqrt(0.51))));
        KnowledgeDocumentReadDto second = documentService.createDocument(ACTOR, "Вторая инструкция",
                file("# D\n\nТекст D\n\n# E\n\nТекст E\n\n# F\n\nТекст F"));
        provider.scriptEmbeddings(List.of(vector(1, 0)));

        KnowledgeSearchResult result = service.search("запрос", Duration.ofSeconds(2));

        assertEquals(5, result.candidates().size());
        assertEquals(List.of(1, 2, 3, 4, 5), result.candidates().stream().map(candidate -> candidate.rank()).toList());
        assertEquals(List.of(first.documentId(), first.documentId(), second.documentId(), first.documentId(),
                second.documentId()), result.candidates().stream().map(candidate -> candidate.documentId()).toList());
        double[] expectedSimilarities = {1.0, 0.9, 0.85, 0.8, 0.75};
        for (int index = 0; index < expectedSimilarities.length; index++) {
            assertEquals(expectedSimilarities[index], result.candidates().get(index).similarity(), 0.0001);
        }

        List<UUID> documentIds = List.of(first.documentId(), second.documentId());
        String queryVector = EmbeddingVectors.toPgVector(vector(1, 0));
        List<KnowledgeSearchCandidateProjection> all = chunks.exactSearch(documentIds, queryVector, 0, 7);
        assertEquals(7, all.size());
        double boundary = all.getLast().getSimilarity();
        List<KnowledgeSearchCandidateProjection> included = chunks.exactSearch(documentIds, queryVector, boundary, 7);
        assertEquals(7, included.size());
        assertEquals(boundary, included.getLast().getSimilarity());
    }

    @Test
    void crossProviderActiveDocumentIsExcluded() {
        KnowledgeDocumentReadDto document = documentService.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1));
        jdbc.update("UPDATE support_bot.knowledge_document SET embedding_provider = 'CLOUD_RU', "
                + "embedding_model = 'ai-sage/Giga-Embeddings-instruct-480M' WHERE id = ?", document.documentId());

        KnowledgeSearchResult result = service.search("запрос", Duration.ofSeconds(2));

        assertTrue(result.snapshotDocumentIds().isEmpty());
        assertEquals(RefusalReason.NO_ACTIVE_KNOWLEDGE, result.refusalReason());
    }

    @Test
    void withdrawnDocumentIsExcludedFromSearch() {
        KnowledgeDocumentReadDto document = documentService.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1));
        documentService.withdrawDocument(document.documentId());
        provider.scriptEmbeddings(List.of(vector(1, 0)));

        KnowledgeSearchResult result = service.search("срок отчёта", Duration.ofSeconds(2));

        assertTrue(result.snapshotDocumentIds().isEmpty());
        assertEquals(RefusalReason.NO_ACTIVE_KNOWLEDGE, result.refusalReason());
    }

    @Test
    void cloudSearchUsesExactInstructionAndRawDocuments() {
        CloudProvider cloud = new CloudProvider(provider);
        KnowledgeSearchService cloudService = new KnowledgeSearchService(documents, chunks, transactionTemplate,
                cloud, properties);
        KnowledgeDocumentService cloudDocuments = new KnowledgeDocumentService(documents, chunks, new MarkdownChunker(),
                cloud, properties, knowledgeMapper, transactionTemplate, Clock.systemUTC());
        cloudDocuments.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1));
        List<String> documentInputs = List.copyOf(cloud.embeddingInputs);
        cloud.embeddingInputs.clear();
        cloud.tokenInputs.clear();

        cloudService.search("срок отчёта", Duration.ofSeconds(2));

        String expected = "Instruct: Найди фрагмент инструкции ИСУП, который содержит ответ на вопрос\n"
                + "Query: срок отчёта";
        assertEquals(List.of(expected), cloud.tokenInputs);
        assertEquals(List.of(expected), cloud.embeddingInputs);
        assertTrue(documentInputs.contains("Отчёты\n\nЗаполните отчёт до пятого рабочего дня."));
        assertFalse(documentInputs.contains(expected));
    }

    @Test
    void oversizedQueryAndZeroVectorAreRejected() {
        provider.scriptTokenCount(513);
        assertThrows(ProviderException.class, () -> service.search("запрос", Duration.ofSeconds(2)));
        assertEquals(0, provider.embeddingCalls());

        provider.reset();
        documentService.createDocument(ACTOR, "Инструкция", file(MARKDOWN_V1));
        provider.scriptEmbeddings(List.of(new float[1024]));
        ProviderException exception = assertThrows(ProviderException.class,
                () -> service.search("запрос", Duration.ofSeconds(2)));
        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, exception.errorCode());
    }

    private float[] vector(float first, float second) {
        float[] vector = new float[1024];
        vector[0] = first;
        vector[1] = second;
        return vector;
    }

    private MockMultipartFile file(String markdown) {
        return new MockMultipartFile("file", "instruction.md", "text/markdown",
                markdown.getBytes(StandardCharsets.UTF_8));
    }

    private static final class CloudProvider implements AiProvider {
        private final ScriptedAiProvider delegate;
        private final List<String> tokenInputs = new ArrayList<>();
        private final List<String> embeddingInputs = new ArrayList<>();

        private CloudProvider(ScriptedAiProvider delegate) {
            this.delegate = delegate;
        }

        @Override
        public ProviderDescriptor descriptor() {
            return new ProviderDescriptor(EmbeddingProvider.CLOUD_RU,
                    "ai-sage/Giga-Embeddings-instruct-480M", 1024, "Cloud-Chat-Test");
        }

        @Override public ClassificationResult classify(ClassificationRequest request, Duration timeout) {
            throw new UnsupportedOperationException();
        }
        @Override public AnswerResult answer(AnswerRequest request, Duration timeout) {
            throw new UnsupportedOperationException();
        }
        @Override public DraftResult draft(DraftRequest request, Duration timeout) {
            throw new UnsupportedOperationException();
        }
        @Override public int countTokens(String text, Duration timeout) {
            tokenInputs.add(text);
            return delegate.countTokens(text, timeout);
        }
        @Override public List<float[]> embed(List<String> texts, Duration timeout) {
            embeddingInputs.addAll(texts);
            return delegate.embed(texts, timeout);
        }
    }
}
