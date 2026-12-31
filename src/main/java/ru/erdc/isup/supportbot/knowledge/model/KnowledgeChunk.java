package ru.erdc.isup.supportbot.knowledge.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ru.erdc.isup.supportbot.common.model.BaseEntity;

/** Проверенный фрагмент документа; вектор читается и записывается только через native SQL. */
@Entity
@Table(name = "knowledge_chunk", schema = "support_bot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class KnowledgeChunk extends BaseEntity {

    /** Документ, к которому относится фрагмент. */
    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    /** Непрерывный порядковый номер внутри документа. */
    @Column(name = "chunk_index", nullable = false)
    private int chunkIndex;

    /** Иерархический путь заголовков. */
    @Column(name = "section_title", nullable = false, columnDefinition = "text")
    private String sectionTitle;

    /** Очищенный текст для отображения и проверки цитат. */
    @Column(nullable = false, columnDefinition = "text")
    private String content;

    /** Точный вход embedding-модели с заголовком. */
    @Column(name = "embedding_text", nullable = false, columnDefinition = "text")
    private String embeddingText;

    /** Фактический token count полного embeddingText. */
    @Column(name = "token_count", nullable = false)
    private int tokenCount;

    /** Создаёт проверенный фрагмент документа с единым временем создания/изменения. */
    public KnowledgeChunk(UUID id, UUID documentId, int chunkIndex, String sectionTitle, String content,
                          String embeddingText, int tokenCount, Instant createdAt) {
        super(id, createdAt, createdAt);
        this.documentId = documentId;
        this.chunkIndex = chunkIndex;
        this.sectionTitle = sectionTitle;
        this.content = content;
        this.embeddingText = embeddingText;
        this.tokenCount = tokenCount;
    }
}
