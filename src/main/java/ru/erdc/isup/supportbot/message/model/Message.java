package ru.erdc.isup.supportbot.message.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.model.BaseEntity;
import ru.erdc.isup.supportbot.message.enumeration.AnswerType;
import ru.erdc.isup.supportbot.message.enumeration.MessageAuthor;

/** Реплика диалога; BOT связан с USER-вопросом через answerToId. */
@Entity
@Table(name = "message", schema = "support_bot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Message extends BaseEntity {

    /** Диалог, которому принадлежит реплика. */
    @Column(name = "dialog_id", nullable = false)
    private UUID dialogId;

    /** Автор реплики, не роль пользователя ИСУП. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MessageAuthor author;

    /** Сохранённый текст реплики. */
    @Column(nullable = false, columnDefinition = "text")
    private String text;

    /** USER-вопрос, на который отвечает BOT; у USER отсутствует. */
    @Column(name = "answer_to_id")
    private UUID answerToId;

    /** Тип BOT-ответа; у USER отсутствует. */
    @Enumerated(EnumType.STRING)
    @Column(name = "answer_type", length = 16)
    private AnswerType answerType;

    /** Результат классификации намерения. */
    @Enumerated(EnumType.STRING)
    @Column(length = 24)
    private Intent intent;

    /** Уверенность классификатора без округления до порога. */
    @Column(precision = 5, scale = 4)
    private BigDecimal confidence;

    /** Действие, выбранное после проверок приложения. */
    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private Action action;

    /** Фактическая либо настроенная chat-модель. */
    @Column(name = "chat_model", length = 256)
    private String chatModel;

    /** Версия набора промптов. */
    @Column(name = "prompt_bundle_version", length = 32)
    private String promptBundleVersion;

    /** SHA-256 набора промптов. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "prompt_bundle_checksum", length = 64)
    private String promptBundleChecksum;

    /** Упорядоченный снимок документов поиска; пустой массив обозначает ответ без базы знаний. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "knowledge_document_ids", columnDefinition = "jsonb")
    private List<UUID> knowledgeDocumentIds;

    /** Предметная причина отказа. */
    @Enumerated(EnumType.STRING)
    @Column(name = "refusal_reason", length = 48)
    private RefusalReason refusalReason;

    /** Безопасный код сохранённой ошибки провайдера. */
    @Enumerated(EnumType.STRING)
    @Column(name = "error_code", length = 48)
    private ProviderErrorCode errorCode;

    private Message(UUID id, UUID dialogId, MessageAuthor author, String text, UUID answerToId,
                    AnswerType answerType, Instant createdAt, Intent intent, BigDecimal confidence, Action action,
                    String chatModel, String promptBundleVersion, String promptBundleChecksum,
                    List<UUID> knowledgeDocumentIds, RefusalReason refusalReason, ProviderErrorCode errorCode) {
        super(id, createdAt, createdAt);
        this.dialogId = dialogId;
        this.author = author;
        this.text = text;
        this.answerToId = answerToId;
        this.answerType = answerType;
        this.intent = intent;
        this.confidence = confidence;
        this.action = action;
        this.chatModel = chatModel;
        this.promptBundleVersion = promptBundleVersion;
        this.promptBundleChecksum = promptBundleChecksum;
        this.knowledgeDocumentIds = knowledgeDocumentIds;
        this.refusalReason = refusalReason;
        this.errorCode = errorCode;
    }

    /** Создаёт USER-реплику с новым ID. */
    public static Message user(UUID dialogId, String text, Instant receivedAt) {
        return new Message(UUID.randomUUID(), dialogId, MessageAuthor.USER, text, null, null, receivedAt,
                null, null, null, null, null, null, null, null, null);
    }

    /** Создаёт BOT-ответ с метаданными сценария либо безопасным кодом ошибки. */
    public static Message bot(UUID dialogId, UUID answerToId, String text, Instant respondedAt,
                              AnswerType answerType, Intent intent, BigDecimal confidence, Action action,
                              String chatModel, String promptBundleVersion, String promptBundleChecksum,
                              List<UUID> knowledgeDocumentIds, RefusalReason refusalReason,
                              ProviderErrorCode errorCode) {
        return new Message(UUID.randomUUID(), dialogId, MessageAuthor.BOT, text, answerToId, answerType, respondedAt,
                intent, confidence, action, chatModel, promptBundleVersion, promptBundleChecksum,
                knowledgeDocumentIds, refusalReason, errorCode);
    }
}
