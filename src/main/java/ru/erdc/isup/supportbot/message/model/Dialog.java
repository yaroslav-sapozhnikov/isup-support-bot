package ru.erdc.isup.supportbot.message.model;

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
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.model.BaseEntity;
import ru.erdc.isup.supportbot.message.enumeration.DialogStatus;

/** Постоянный диалог владельца; несколько диалогов владельца могут быть активны одновременно. */
@Entity
@Table(name = "dialog", schema = "support_bot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Dialog extends BaseEntity {

    /** Устойчивый JWT sub владельца. */
    @Column(name = "owner_keycloak_id", nullable = false, length = 255)
    private String ownerKeycloakId;

    /** Ключ идемпотентного создания диалога. */
    @Column(name = "creation_request_id", nullable = false)
    private UUID creationRequestId;

    /** Неизменное название по началу первой реплики. */
    @Column(nullable = false, length = 80)
    private String title;

    /** Доступность диалога для новых отправок. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DialogStatus status;

    /** Время приёма первой реплики. */
    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    /** Время последнего нового BOT-ответа; повторы и закрытие его не меняют. */
    @Column(name = "last_activity_at", nullable = false)
    private Instant lastActivityAt;

    /** Время первого успешного закрытия. */
    @Column(name = "closed_at")
    private Instant closedAt;

    /** Текущее намерение сценария. */
    @Enumerated(EnumType.STRING)
    @Column(name = "scenario_intent", length = 24)
    private Intent scenarioIntent;

    /** Ожидание ответа на уточняющий вопрос. */
    @Column(name = "awaiting_clarification", nullable = false)
    private boolean awaitingClarification;

    /** Серия безрезультатных ответов на текущее уточнение, от 0 до 3. */
    @Column(name = "clarification_failures", nullable = false)
    private int clarificationFailures;

    /** Ожидание текстового согласия на создание обращения. */
    @Column(name = "awaiting_request_confirmation", nullable = false)
    private boolean awaitingRequestConfirmation;

    /** Применяет вычисленный конечным автоматом снимок сценария. */
    public void applyScenario(Intent scenarioIntent, boolean awaitingClarification,
                              boolean awaitingRequestConfirmation, int clarificationFailures) {
        this.scenarioIntent = scenarioIntent;
        this.awaitingClarification = awaitingClarification;
        this.awaitingRequestConfirmation = awaitingRequestConfirmation;
        this.clarificationFailures = clarificationFailures;
    }

    /** Устанавливает CLOSED и переданное время; сервис вызывает метод только для ACTIVE. */
    public void close(Instant closedAt) {
        this.status = DialogStatus.CLOSED;
        this.closedAt = closedAt;
    }
}
