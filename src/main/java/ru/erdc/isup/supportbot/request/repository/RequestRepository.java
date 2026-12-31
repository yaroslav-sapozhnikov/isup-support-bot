package ru.erdc.isup.supportbot.request.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;
import ru.erdc.isup.supportbot.request.model.Request;

/** Доступ к обращениям, блокировкам редактирования и генераторам номеров. */
public interface RequestRepository extends JpaRepository<Request, UUID>, JpaSpecificationExecutor<Request> {

    /** Возвращает единственное обращение диалога. */
    Optional<Request> findByDialogId(UUID dialogId);

    /** Возвращает связь с диалогом без предварительной загрузки всей сущности. */
    @Query("SELECT r.dialogId FROM Request r WHERE r.id = :id")
    Optional<UUID> findDialogIdById(@Param("id") UUID id);

    /** Возвращает подтверждённую запись. */
    Optional<Request> findByIdAndStatusNot(UUID id, RequestStatus status);

    /** Блокирует запись владельца для ручной правки или подтверждения. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Request r WHERE r.id = :id AND r.reporterKeycloakId = :reporterId")
    Optional<Request> findOwnedForUpdate(@Param("id") UUID id, @Param("reporterId") String reporterId);

    /** Блокирует подтверждённую запись для смены рабочего статуса. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Request r WHERE r.id = :id AND r.status <> 'FORMING'")
    Optional<Request> findConfirmedForUpdate(@Param("id") UUID id);

    /** Считает подтверждённые обращения по типам за всё время и два скользящих периода. */
    @Query(value = """
            SELECT
                COUNT(*) FILTER (WHERE request_type = 'BUG_REPORT') AS all_bug_reports,
                COUNT(*) FILTER (WHERE request_type = 'ESCALATION') AS all_escalations,
                COUNT(*) FILTER (WHERE request_type = 'BUG_REPORT' AND confirmed_at >= :from24) AS last24_bug_reports,
                COUNT(*) FILTER (WHERE request_type = 'ESCALATION' AND confirmed_at >= :from24) AS last24_escalations,
                COUNT(*) FILTER (WHERE request_type = 'BUG_REPORT' AND confirmed_at >= :from30) AS last30_bug_reports,
                COUNT(*) FILTER (WHERE request_type = 'ESCALATION' AND confirmed_at >= :from30) AS last30_escalations
            FROM support_bot.request
            WHERE confirmed_at IS NOT NULL
            """, nativeQuery = true)
    RequestAnalyticsProjection analytics(@Param("from24") Instant from24, @Param("from30") Instant from30);

    /** Возвращает следующее значение последовательности номеров баг-репортов. */
    @Query(value = "SELECT nextval('support_bot.bug_report_number_seq')", nativeQuery = true)
    Long nextBugNumber();

    /** Возвращает следующее значение последовательности номеров эскалаций. */
    @Query(value = "SELECT nextval('support_bot.escalation_number_seq')", nativeQuery = true)
    Long nextEscalationNumber();
}
