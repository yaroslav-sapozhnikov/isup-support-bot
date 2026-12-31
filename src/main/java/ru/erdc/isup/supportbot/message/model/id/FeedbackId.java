package ru.erdc.isup.supportbot.message.model.id;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Составной ключ единственной оценки BOT-ответа пользователем. */
@Embeddable
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
@AllArgsConstructor
@EqualsAndHashCode
public class FeedbackId {
    /** Идентификатор BOT-ответа. */
    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    /** Идентификатор пользователя, оставившего оценку. */
    @Column(name = "keycloak_id", nullable = false, length = 255)
    private String keycloakId;
}
