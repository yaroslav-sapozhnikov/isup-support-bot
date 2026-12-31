package ru.erdc.isup.supportbot.request.model;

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
import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.common.model.BaseEntity;
import ru.erdc.isup.supportbot.request.enumeration.RequestPriority;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;

/** Черновик либо подтверждённое обращение владельца диалога. */
@Entity
@Table(name = "request", schema = "support_bot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Request extends BaseEntity {
    /** Тип обращения. */
    @Enumerated(EnumType.STRING)
    @Column(name = "request_type", nullable = false, length = 16)
    private RequestType requestType;

    /** Идентификатор связанного диалога. */
    @Column(name = "dialog_id", nullable = false)
    private UUID dialogId;

    /** USER-реплика, подтвердившая создание черновика. */
    @Column(name = "source_message_id", nullable = false)
    private UUID sourceMessageId;

    /** Keycloak ID автора записи. */
    @Column(name = "reporter_keycloak_id", nullable = false, length = 255)
    private String reporterKeycloakId;

    /** Текущее состояние записи. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RequestStatus status;

    /** Приоритет обработки записи. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RequestPriority priority;

    /** Номер редакции черновика. */
    @Column(nullable = false)
    private int revision;

    /** Заголовок обращения. */
    @Column(length = 200)
    private String title;

    /** Описание обращения в ограниченном Markdown. */
    @Column(columnDefinition = "text")
    private String description;

    /** Постоянный номер подтверждённой записи. */
    @Column(length = 32)
    private String number;

    /** Время явного подтверждения. */
    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    private Request(UUID id, RequestType requestType, UUID dialogId, UUID sourceMessageId, String reporterKeycloakId,
                    RequestStatus status, RequestPriority priority, int revision, String title, String description,
                    String number, Instant createdAt, Instant updatedAt, Instant confirmedAt) {
        super(id, createdAt, updatedAt);
        this.requestType = requestType;
        this.dialogId = dialogId;
        this.sourceMessageId = sourceMessageId;
        this.reporterKeycloakId = reporterKeycloakId;
        this.status = status;
        this.priority = priority;
        this.revision = revision;
        this.title = title;
        this.description = description;
        this.number = number;
        this.confirmedAt = confirmedAt;
    }

    /** Создаёт первую FORMING-редакцию без номера и подтверждения. */
    public static Request forming(RequestType type, UUID dialogId, UUID sourceMessageId, String reporterId,
                                  RequestData data, Instant now) {
        return new Request(UUID.randomUUID(), type, dialogId, sourceMessageId, reporterId,
                RequestStatus.FORMING, RequestPriority.NORMAL, 1, data.title(), data.description(),
                null, now, now, null);
    }

    /** Возвращает текущее содержимое обращения. */
    public RequestData data() {
        return new RequestData(title, description);
    }

    /** Сохраняет ручную редакцию и увеличивает revision только при фактическом изменении. */
    public void applyManual(RequestData data) {
        if (data().equals(data)) {
            return;
        }
        title = data.title();
        description = data.description();
        revision++;
    }

    /** Переводит проверенную редакцию в PENDING с постоянным номером. */
    public void confirm(String number, Instant now) {
        this.number = number;
        confirmedAt = now;
        status = RequestStatus.PENDING;
    }

    /** Меняет рабочий статус без изменения подтверждённой редакции. */
    public void changeStatus(RequestStatus status) {
        if (this.status != status) {
            this.status = status;
        }
    }
}
