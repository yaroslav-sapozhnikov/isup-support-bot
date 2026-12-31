package ru.erdc.isup.supportbot.knowledge.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.erdc.isup.supportbot.ai.model.record.SearchCandidate;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.knowledge.model.record.KnowledgeSearchResult;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeChunkRepository;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeDocumentRepository;
import ru.erdc.isup.supportbot.knowledge.repository.projection.KnowledgeSearchCandidateProjection;

/** Выполняет поиск проверенных фрагментов в активных документах текущего embedding-профиля. */
@Service
public class KnowledgeSearchService {
    private static final String CLOUD_QUERY_PREFIX =
            "Instruct: Найди фрагмент инструкции ИСУП, который содержит ответ на вопрос\nQuery: ";

    private final KnowledgeDocumentRepository knowledgeDocumentRepository;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final TransactionTemplate transactionTemplate;
    private final AiProvider provider;
    private final SupportBotProperties properties;

    public KnowledgeSearchService(KnowledgeDocumentRepository knowledgeDocumentRepository,
                                  KnowledgeChunkRepository knowledgeChunkRepository,
                                  TransactionTemplate transactionTemplate, AiProvider provider,
                                  SupportBotProperties properties) {
        this.knowledgeDocumentRepository = knowledgeDocumentRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.transactionTemplate = transactionTemplate;
        this.provider = provider;
        this.properties = properties;
    }

    /** Выполняет token count и embedding фактического входа, затем точный поиск по совместимому snapshot. */
    public KnowledgeSearchResult search(String searchQuery, Duration timeout) {
        String embeddingInput = provider.descriptor().embeddingProvider() == EmbeddingProvider.CLOUD_RU
                ? CLOUD_QUERY_PREFIX + searchQuery : searchQuery;
        int tokenCount = provider.countTokens(embeddingInput, timeout);
        if (tokenCount > properties.getKnowledge().getMaxQueryTokens()) {
            throw ProviderException.invalidResponse("Провайдер вернул некорректные векторы");
        }
        List<float[]> vectors = provider.embed(List.of(embeddingInput), timeout);
        EmbeddingVectors.validate(vectors, 1, provider.descriptor().embeddingDimensions());
        List<UUID> snapshot = inTransaction(() -> knowledgeDocumentRepository.findActiveDocumentIds(
                provider.descriptor().embeddingProvider().name(), provider.descriptor().embeddingModel()));
        if (snapshot.isEmpty()) {
            return new KnowledgeSearchResult(snapshot, List.of(), RefusalReason.NO_ACTIVE_KNOWLEDGE);
        }
        List<SearchCandidate> candidates = exactSearch(snapshot, vectors.getFirst(),
                properties.getKnowledge().getTopK(), properties.getKnowledge().getSimilarityThreshold());
        return new KnowledgeSearchResult(snapshot, candidates,
                candidates.isEmpty() ? RefusalReason.LOW_SIMILARITY : null);
    }

    private List<SearchCandidate> exactSearch(List<UUID> snapshotDocumentIds, float[] queryVector,
                                              int topK, double threshold) {
        return inTransaction(() -> {
            List<KnowledgeSearchCandidateProjection> rows = knowledgeChunkRepository.exactSearch(snapshotDocumentIds,
                    EmbeddingVectors.toPgVector(queryVector), threshold, topK);
            List<SearchCandidate> candidates = new ArrayList<>();
            for (KnowledgeSearchCandidateProjection row : rows) {
                double similarity = row.getSimilarity();
                if (!Double.isFinite(similarity) || similarity < threshold) {
                    continue;
                }
                candidates.add(new SearchCandidate(row.getId(), row.getDocumentId(), candidates.size() + 1, similarity,
                        row.getSectionTitle(), row.getContent()));
            }
            return candidates;
        });
    }

    private <T> T inTransaction(Supplier<T> operation) {
        return Objects.requireNonNull(transactionTemplate.execute(status -> operation.get()));
    }
}
