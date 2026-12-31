package ru.erdc.isup.supportbot.knowledge.repository;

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
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;

/** Доступ к неизменяемым документам и условным переходам их статусов. */
public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocument, UUID> {

    /** Блокирует документ при ручном отзыве и завершении подготовки. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM KnowledgeDocument d WHERE d.id = :id")
    Optional<KnowledgeDocument> findByIdForUpdate(@Param("id") UUID id);

    /** Блокирует live-документ с тем же содержимым при повторной загрузке. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT d FROM KnowledgeDocument d
            WHERE d.checksum = :checksum AND d.status IN ('PREPARING', 'ACTIVE')
            """)
    Optional<KnowledgeDocument> findLiveByChecksumForUpdate(@Param("checksum") String checksum);

    /** Активирует только ожидающий подготовки документ. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE support_bot.knowledge_document
            SET status = 'ACTIVE', activated_at = :now, updated_at = :now
            WHERE id = :id AND status = 'PREPARING'
            """, nativeQuery = true)
    int activate(@Param("id") UUID id, @Param("now") Instant now);

    /** Помечает ошибкой только ожидающий подготовки документ. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE support_bot.knowledge_document
            SET status = 'FAILED', failure_code = :failureCode, updated_at = :now
            WHERE id = :id AND status = 'PREPARING'
            """, nativeQuery = true)
    int fail(@Param("id") UUID id, @Param("failureCode") String failureCode, @Param("now") Instant now);

    /** Отзывает документ; повторный отзыв не меняет исходное withdrawnAt. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE support_bot.knowledge_document
            SET status = 'WITHDRAWN', withdrawn_at = :now, updated_at = :now, failure_code = NULL
            WHERE id = :id AND status <> 'WITHDRAWN'
            """, nativeQuery = true)
    int withdraw(@Param("id") UUID id, @Param("now") Instant now);

    /** Возвращает снимок ACTIVE только текущего embedding-профиля. */
    @Query(value = """
            SELECT id FROM support_bot.knowledge_document
            WHERE status = 'ACTIVE' AND embedding_provider = :provider AND embedding_model = :model
            ORDER BY id
            """, nativeQuery = true)
    List<UUID> findActiveDocumentIds(@Param("provider") String provider, @Param("model") String model);
}
