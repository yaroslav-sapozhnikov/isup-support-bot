package ru.erdc.isup.supportbot.message.model;

import ru.erdc.isup.supportbot.message.model.id.FeedbackId;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** Оценка конкретного BOT-ответа владельцем диалога. */
@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(name = "feedback", schema = "support_bot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Feedback {
    /** Идентификатор сущности. */
    @EmbeddedId
    private FeedbackId id;

    /** Необязательный комментарий оценки. */
    @Column(length = 2000)
    private String comment;

    /** Время создания сущности. */
    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Время последнего изменения сущности. */
    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Оценка ответа от 1 до 5. */
    @Column(nullable = false)
    private int rating;

    /** Создаёт первую оценку; технические timestamps заполняет JPA auditing. */
    public static Feedback create(UUID messageId, String ownerId, int rating, String comment) {
        return new Feedback(new FeedbackId(messageId, ownerId), comment, null, null, rating);
    }

    /** Изменяет оценку только при фактическом отличии содержимого. */
    public void update(int rating, String comment) {
        if (this.rating != rating || !java.util.Objects.equals(this.comment, comment)) {
            this.rating = rating;
            this.comment = comment;
        }
    }
}
