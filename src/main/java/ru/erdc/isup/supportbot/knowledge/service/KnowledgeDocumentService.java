package ru.erdc.isup.supportbot.knowledge.service;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.ProviderDescriptor;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.exception.KnowledgeOperationException;
import ru.erdc.isup.supportbot.common.exception.KnowledgeValidationException;
import ru.erdc.isup.supportbot.common.util.StringUtils;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeChunkReadDto;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeDocumentListReadDto;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeDocumentReadDto;
import ru.erdc.isup.supportbot.knowledge.enumeration.KnowledgeDocumentStatus;
import ru.erdc.isup.supportbot.knowledge.mapping.KnowledgeMapper;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeChunk;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;
import ru.erdc.isup.supportbot.knowledge.model.record.ChunkEmbedding;
import ru.erdc.isup.supportbot.knowledge.model.record.KnowledgePreparation;
import ru.erdc.isup.supportbot.knowledge.model.record.MarkdownUpload;
import ru.erdc.isup.supportbot.knowledge.model.record.PreparedChunk;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeChunkRepository;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeDocumentRepository;
import ru.erdc.isup.supportbot.knowledge.repository.projection.KnowledgeChunkStatisticsProjection;

/** Загружает неизменяемые Markdown-документы, подготавливает embeddings и управляет их жизненным циклом. */
@Service
public class KnowledgeDocumentService {
    private final KnowledgeDocumentRepository knowledgeDocumentRepository;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final MarkdownChunker chunker;
    private final AiProvider provider;
    private final SupportBotProperties properties;
    private final KnowledgeMapper knowledgeMapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public KnowledgeDocumentService(KnowledgeDocumentRepository knowledgeDocumentRepository,
                                    KnowledgeChunkRepository knowledgeChunkRepository, MarkdownChunker chunker,
                                    AiProvider provider, SupportBotProperties properties,
                                    KnowledgeMapper knowledgeMapper, TransactionTemplate transactionTemplate,
                                    Clock clock) {
        this.knowledgeDocumentRepository = knowledgeDocumentRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.chunker = chunker;
        this.provider = provider;
        this.properties = properties;
        this.knowledgeMapper = knowledgeMapper;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /** Создаёт документ либо возвращает ACTIVE с тем же названием и checksum без повторных AI-вызовов. */
    public KnowledgeDocumentReadDto createDocument(String actor, String rawTitle, MultipartFile file) {
        String title = validateTitle(rawTitle);
        MarkdownUpload upload = MarkdownUploadReader.read(file);
        KnowledgePreparation preparation;
        try {
            preparation = reserve(actor, title, upload);
        } catch (DataIntegrityViolationException exception) {
            preparation = reserve(actor, title, upload);
        }
        prepareIfNeeded(preparation);
        UUID documentId = preparation.document().getId();
        return toReadDto(inTransaction(() -> getDocument(documentId)));
    }

    /** Вручную отзывает документ из поиска, сохраняя его старые источники. */
    public KnowledgeDocumentReadDto withdrawDocument(UUID documentId) {
        KnowledgeDocument document = inTransaction(() -> {
            knowledgeDocumentRepository.findByIdForUpdate(documentId)
                    .orElseThrow(() -> new KnowledgeOperationException(ErrorCode.KNOWLEDGE_DOCUMENT_NOT_FOUND));
            knowledgeDocumentRepository.withdraw(documentId, clock.instant());
            return getDocument(documentId);
        });
        return toReadDto(document);
    }

    /** Возвращает плоский список всех неизменяемых документов. */
    @Transactional(readOnly = true)
    public KnowledgeDocumentListReadDto listDocuments() {
        return new KnowledgeDocumentListReadDto(knowledgeDocumentRepository.findAll(Sort.by("id")).stream()
                .map(this::toReadDto).toList());
    }

    /** Возвращает фрагмент только ACTIVE/WITHDRAWN документа для проверки источника. */
    @Transactional(readOnly = true)
    public KnowledgeChunkReadDto readChunk(UUID chunkId) {
        KnowledgeChunk chunk = knowledgeChunkRepository.findById(chunkId)
                .orElseThrow(() -> new KnowledgeOperationException(ErrorCode.KNOWLEDGE_CHUNK_NOT_FOUND));
        KnowledgeDocument document = getDocument(chunk.getDocumentId());
        if (document.getStatus() != KnowledgeDocumentStatus.ACTIVE
                && document.getStatus() != KnowledgeDocumentStatus.WITHDRAWN) {
            throw new KnowledgeOperationException(ErrorCode.KNOWLEDGE_CHUNK_NOT_FOUND);
        }
        return knowledgeMapper.toReadDto(chunk, document);
    }

    /** Атомарно сохраняет полный проверенный набор чанков текущей PREPARING-записи. */
    List<KnowledgeChunk> saveChunks(UUID documentId, List<PreparedChunk> prepared) {
        return inTransaction(() -> {
            requirePreparing(documentId);
            List<KnowledgeChunk> existing = knowledgeChunkRepository.findByDocumentIdOrderByChunkIndex(documentId);
            if (!existing.isEmpty()) {
                return existing;
            }
            List<KnowledgeChunk> saved = new ArrayList<>();
            for (PreparedChunk chunk : prepared) {
                saved.add(new KnowledgeChunk(UUID.randomUUID(), documentId, chunk.chunkIndex(),
                        chunk.sectionTitle(), chunk.content(), chunk.embeddingText(), chunk.tokenCount(),
                        clock.instant()));
            }
            knowledgeChunkRepository.saveAll(saved);
            knowledgeChunkRepository.flush();
            return saved;
        });
    }

    /** Сохраняет один batch векторов только для PREPARING-документа. */
    void saveEmbeddings(UUID documentId, List<ChunkEmbedding> embeddings) {
        transactionTemplate.executeWithoutResult(status -> {
            requirePreparing(documentId);
            for (ChunkEmbedding embedding : embeddings) {
                if (knowledgeChunkRepository.updateEmbedding(documentId, embedding.chunkId(),
                        EmbeddingVectors.toPgVector(embedding.vector())) != 1) {
                    throw new KnowledgeOperationException(ErrorCode.KNOWLEDGE_DOCUMENT_NOT_PREPARING);
                }
            }
        });
    }

    /** Активирует только полный набор с непрерывными индексами и ненулевыми vector(1024). */
    KnowledgeDocument activate(UUID documentId) {
        return inTransaction(() -> {
            requirePreparing(documentId);
            KnowledgeChunkStatisticsProjection stats = knowledgeChunkRepository.getStatistics(documentId);
            long total = stats.getTotal();
            boolean complete = total > 0
                    && total == stats.getEmbedded()
                    && total == stats.getDistinctIndexes()
                    && stats.getMinIndex() == 0
                    && stats.getMaxIndex() == total - 1
                    && Boolean.TRUE.equals(stats.getValid());
            if (!complete) {
                throw ProviderException.invalidResponse("Количество векторов не совпадает с количеством фрагментов");
            }
            if (knowledgeDocumentRepository.activate(documentId, clock.instant()) != 1) {
                throw new KnowledgeOperationException(ErrorCode.KNOWLEDGE_DOCUMENT_NOT_PREPARING);
            }
            return getDocument(documentId);
        });
    }

    /** Помечает ошибкой только запись, которая ещё остаётся PREPARING. */
    void fail(UUID documentId, String failureCode) {
        transactionTemplate.executeWithoutResult(status ->
                knowledgeDocumentRepository.fail(documentId, failureCode, clock.instant()));
    }

    private KnowledgePreparation reserve(String actor, String title, MarkdownUpload upload) {
        return inTransaction(() -> {
            var existing = knowledgeDocumentRepository.findLiveByChecksumForUpdate(upload.checksum());
            if (existing.isPresent()) {
                KnowledgeDocument document = existing.get();
                requireProfile(document, provider.descriptor());
                if (document.getStatus() == KnowledgeDocumentStatus.PREPARING) {
                    throw new KnowledgeOperationException(ErrorCode.KNOWLEDGE_PREPARATION_IN_PROGRESS);
                }
                if (!document.getTitle().equals(title)) {
                    throw new KnowledgeOperationException(ErrorCode.KNOWLEDGE_CONTENT_CONFLICT);
                }
                return new KnowledgePreparation(document, false);
            }
            ProviderDescriptor descriptor = provider.descriptor();
            KnowledgeDocument document = new KnowledgeDocument(UUID.randomUUID(), title, upload.markdown(),
                    upload.checksum(), descriptor.embeddingProvider(), descriptor.embeddingModel(),
                    descriptor.embeddingDimensions(), actor, clock.instant());
            return new KnowledgePreparation(knowledgeDocumentRepository.saveAndFlush(document), true);
        });
    }

    private void prepareIfNeeded(KnowledgePreparation preparation) {
        if (!preparation.preparationRequired()) {
            return;
        }
        UUID documentId = preparation.document().getId();
        long deadline = System.nanoTime() + properties.getAi().getOperationTimeout().toNanos();
        try {
            List<PreparedChunk> prepared = chunker.chunk(preparation.document().getMarkdown(), provider,
                    remaining(deadline));
            saveChunks(documentId, prepared);
            List<KnowledgeChunk> missing = inTransaction(() ->
                    knowledgeChunkRepository.findMissingEmbeddings(documentId));
            int batchSize = properties.getKnowledge().getEmbeddingBatchSize();
            for (int offset = 0; offset < missing.size(); offset += batchSize) {
                List<KnowledgeChunk> batch = missing.subList(offset, Math.min(offset + batchSize, missing.size()));
                List<float[]> vectors = provider.embed(batch.stream()
                        .map(KnowledgeChunk::getEmbeddingText).toList(), remaining(deadline));
                EmbeddingVectors.validate(vectors, batch.size(), provider.descriptor().embeddingDimensions());
                List<ChunkEmbedding> embeddings = new ArrayList<>();
                for (int index = 0; index < batch.size(); index++) {
                    embeddings.add(new ChunkEmbedding(batch.get(index).getId(), vectors.get(index)));
                }
                saveEmbeddings(documentId, embeddings);
            }
            activate(documentId);
        } catch (RuntimeException exception) {
            fail(documentId, failureCode(exception));
            throw exception;
        }
    }

    private KnowledgeDocument getDocument(UUID documentId) {
        return knowledgeDocumentRepository.findById(documentId)
                .orElseThrow(() -> new KnowledgeOperationException(ErrorCode.KNOWLEDGE_DOCUMENT_NOT_FOUND));
    }

    private KnowledgeDocument requirePreparing(UUID documentId) {
        KnowledgeDocument document = knowledgeDocumentRepository.findByIdForUpdate(documentId)
                .orElseThrow(() -> new KnowledgeOperationException(ErrorCode.KNOWLEDGE_DOCUMENT_NOT_FOUND));
        if (document.getStatus() != KnowledgeDocumentStatus.PREPARING) {
            throw new KnowledgeOperationException(ErrorCode.KNOWLEDGE_DOCUMENT_NOT_PREPARING);
        }
        return document;
    }

    private void requireProfile(KnowledgeDocument document, ProviderDescriptor descriptor) {
        if (document.getEmbeddingProvider() != descriptor.embeddingProvider()
                || !document.getEmbeddingModel().equals(descriptor.embeddingModel())
                || document.getEmbeddingDimensions() != descriptor.embeddingDimensions()) {
            throw new KnowledgeOperationException(ErrorCode.EMBEDDING_PROFILE_CONFLICT);
        }
    }

    private KnowledgeDocumentReadDto toReadDto(KnowledgeDocument document) {
        return knowledgeMapper.toReadDto(document, knowledgeChunkRepository.countByDocumentId(document.getId()));
    }

    private Duration remaining(long deadline) {
        Duration remaining = Duration.ofNanos(deadline - System.nanoTime());
        if (remaining.isNegative() || remaining.isZero()) {
            throw new ProviderException(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        }
        return remaining;
    }

    private String failureCode(RuntimeException exception) {
        if (exception instanceof KnowledgeValidationException validation) {
            return validation.code().name();
        }
        if (exception instanceof KnowledgeOperationException operation) {
            return operation.code().name();
        }
        if (exception instanceof ProviderException providerException) {
            return providerException.errorCode().name();
        }
        return ErrorCode.PREPARATION_FAILED.name();
    }

    private String validateTitle(String rawTitle) {
        String title = StringUtils.trimToNull(rawTitle);
        if (title == null || title.length() > 200) {
            throw new KnowledgeValidationException(ErrorCode.VALIDATION_ERROR);
        }
        return title;
    }

    private <T> T inTransaction(Supplier<T> operation) {
        return Objects.requireNonNull(transactionTemplate.execute(status -> operation.get()));
    }
}
