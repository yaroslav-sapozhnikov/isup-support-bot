package ru.erdc.isup.supportbot.knowledge.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.common.model.BaseEntity;
import ru.erdc.isup.supportbot.knowledge.enumeration.KnowledgeDocumentStatus;

/** Неизменяемая редакция Markdown с профилем embeddings и состоянием подготовки. */
@Entity
@Table(name = "knowledge_document", schema = "support_bot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class KnowledgeDocument extends BaseEntity {

    /** Название, показываемое в списке документов и источнике ответа. */
    @Column(nullable = false, length = 200)
    private String title;

    /** Нормализованный исходный Markdown. */
    @Column(nullable = false, columnDefinition = "text")
    private String markdown;

    /** SHA-256 нормализованного Markdown. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 64)
    private String checksum;

    /** Состояние жизненного цикла документа. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private KnowledgeDocumentStatus status;

    /** Происхождение векторов, исключающее смешение корпусов. */
    @Enumerated(EnumType.STRING)
    @Column(name = "embedding_provider", nullable = false, length = 16)
    private EmbeddingProvider embeddingProvider;

    /** Точная embedding-модель документа. */
    @Column(name = "embedding_model", nullable = false, length = 128)
    private String embeddingModel;

    /** Подтверждённая размерность векторов. */
    @Column(name = "embedding_dimensions", nullable = false)
    private int embeddingDimensions;

    /** JWT sub автора загрузки. */
    @Column(name = "created_by", nullable = false, length = 255)
    private String createdBy;

    /** Время успешной активации. */
    @Column(name = "activated_at")
    private Instant activatedAt;

    /** Время ручного исключения из поиска. */
    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    /** Безопасный код ошибки FAILED. */
    @Column(name = "failure_code", length = 64)
    private String failureCode;

    /** Создаёт новую попытку подготовки документа. */
    public KnowledgeDocument(UUID id, String title, String markdown, String checksum,
                             EmbeddingProvider embeddingProvider, String embeddingModel, int embeddingDimensions,
                             String createdBy, Instant createdAt) {
        super(id, createdAt, createdAt);
        this.title = title;
        this.markdown = markdown;
        this.checksum = checksum;
        this.status = KnowledgeDocumentStatus.PREPARING;
        this.embeddingProvider = embeddingProvider;
        this.embeddingModel = embeddingModel;
        this.embeddingDimensions = embeddingDimensions;
        this.createdBy = createdBy;
    }
}
