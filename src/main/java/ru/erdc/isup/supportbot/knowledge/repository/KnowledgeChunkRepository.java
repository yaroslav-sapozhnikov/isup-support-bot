package ru.erdc.isup.supportbot.knowledge.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeChunk;
import ru.erdc.isup.supportbot.knowledge.repository.projection.KnowledgeChunkStatisticsProjection;
import ru.erdc.isup.supportbot.knowledge.repository.projection.KnowledgeSearchCandidateProjection;

/** Доступ к текстам фрагментов; pgvector-значения вынесены в native SQL. */
public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunk, UUID> {

    /** Возвращает полный сохранённый набор документа в исходном порядке. */
    List<KnowledgeChunk> findByDocumentIdOrderByChunkIndex(UUID documentId);

    /** Проверяет число фрагментов перед активацией. */
    long countByDocumentId(UUID documentId);

    /** Возвращает только чанки текущего документа, которым ещё нужен вектор. */
    @Query(value = """
            SELECT * FROM support_bot.knowledge_chunk
            WHERE document_id = :documentId AND embedding IS NULL
            ORDER BY chunk_index
            """, nativeQuery = true)
    List<KnowledgeChunk> findMissingEmbeddings(@Param("documentId") UUID documentId);

    /** Записывает вектор строго в чанк текущего документа. */
    @Modifying
    @Query(value = """
            UPDATE support_bot.knowledge_chunk SET embedding = CAST(:vector AS vector)
            WHERE id = :chunkId AND document_id = :documentId
            """, nativeQuery = true)
    int updateEmbedding(@Param("documentId") UUID documentId,
                        @Param("chunkId") UUID chunkId,
                        @Param("vector") String vector);

    /** Проверяет полноту индексов и векторов перед активацией документа. */
    @Query(value = """
            SELECT COUNT(*) AS total, COUNT(embedding) AS embedded,
                   COUNT(DISTINCT chunk_index) AS "distinctIndexes",
                   MIN(chunk_index) AS "minIndex", MAX(chunk_index) AS "maxIndex",
                   BOOL_AND(vector_dims(embedding) = 1024 AND vector_norm(embedding) > 0) AS valid
            FROM support_bot.knowledge_chunk WHERE document_id = :documentId
            """, nativeQuery = true)
    KnowledgeChunkStatisticsProjection getStatistics(@Param("documentId") UUID documentId);

    /** Выполняет точный cosine topK/threshold внутри заданного снимка документов. */
    @Query(value = """
            SELECT c.id AS id, c.document_id AS "documentId", c.section_title AS "sectionTitle",
                   c.content AS content,
                   1 - (c.embedding <=> CAST(:queryVector AS vector)) AS similarity
            FROM support_bot.knowledge_chunk c
            WHERE c.document_id IN (:documentIds) AND vector_norm(c.embedding) > 0
              AND 1 - (c.embedding <=> CAST(:queryVector AS vector)) >= :threshold
            ORDER BY c.embedding <=> CAST(:queryVector AS vector), c.id
            LIMIT :topK
            """, nativeQuery = true)
    List<KnowledgeSearchCandidateProjection> exactSearch(@Param("documentIds") List<UUID> documentIds,
                                                         @Param("queryVector") String queryVector,
                                                         @Param("threshold") double threshold,
                                                         @Param("topK") int topK);
}
