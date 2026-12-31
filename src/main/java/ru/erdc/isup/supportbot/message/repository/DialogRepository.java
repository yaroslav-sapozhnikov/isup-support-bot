package ru.erdc.isup.supportbot.message.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.erdc.isup.supportbot.message.model.Dialog;

/** Доступ к диалогам с фильтрацией владельца и короткими блокировками строк. */
public interface DialogRepository extends JpaRepository<Dialog, UUID> {

    /** Возвращает диалоги владельца по убыванию активности и ID. */
    List<Dialog> findByOwnerKeycloakIdOrderByLastActivityAtDescIdDesc(String ownerKeycloakId);

    /** Находит диалог только при совпадении ID и владельца. */
    Optional<Dialog> findByIdAndOwnerKeycloakId(UUID id, String ownerKeycloakId);

    /** Находит исходный диалог по ключу идемпотентного создания. */
    Optional<Dialog> findByOwnerKeycloakIdAndCreationRequestId(String ownerKeycloakId, UUID creationRequestId);

    /** Блокирует исходный диалог по ключу создания. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Dialog d WHERE d.ownerKeycloakId = :ownerId AND d.creationRequestId = :requestId")
    Optional<Dialog> findByCreationRequestForUpdate(@Param("ownerId") String ownerId,
                                                    @Param("requestId") UUID requestId);

    /** Блокирует диалог по ID для финализации. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Dialog d WHERE d.id = :id")
    Optional<Dialog> findByIdForUpdate(@Param("id") UUID id);

    /** Блокирует строку выбранного диалога владельца. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Dialog d WHERE d.id = :id AND d.ownerKeycloakId = :ownerId")
    Optional<Dialog> findOwnedForUpdate(@Param("id") UUID id, @Param("ownerId") String ownerId);

    /** Вставляет диалог либо ничего не делает при конфликте ключа создания. */
    @Modifying
    @Query(value = """
            INSERT INTO support_bot.dialog (
                id, owner_keycloak_id, creation_request_id, title, status, started_at, last_activity_at, closed_at,
                created_at, updated_at
            ) VALUES (
                :id, :ownerId, :requestId, :title, 'ACTIVE', :receivedAt, :receivedAt, NULL,
                :receivedAt, :receivedAt
            )
            ON CONFLICT (owner_keycloak_id, creation_request_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id,
                       @Param("ownerId") String ownerId,
                       @Param("requestId") UUID requestId,
                       @Param("title") String title,
                       @Param("receivedAt") Instant receivedAt);

    /** Монотонно обновляет активность и очищает persistence context для свежего чтения. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE support_bot.dialog
            SET last_activity_at = GREATEST(last_activity_at, :respondedAt),
                updated_at = GREATEST(updated_at, :respondedAt)
            WHERE id = :dialogId
            """, nativeQuery = true)
    void updateLastActivity(@Param("dialogId") UUID dialogId, @Param("respondedAt") Instant respondedAt);
}
