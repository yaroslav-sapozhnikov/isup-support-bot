package ru.erdc.isup.supportbot.message.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.erdc.isup.supportbot.message.enumeration.MessageAuthor;
import ru.erdc.isup.supportbot.message.model.Message;

/** Доступ к репликам внутри конкретного диалога. */
public interface MessageRepository extends JpaRepository<Message, UUID> {

    /** Находит BOT-ответ по USER-вопросу, исключая связь с другим диалогом. */
    Optional<Message> findByDialogIdAndAnswerToId(UUID dialogId, UUID answerToId);

    /** Находит реплику по ID в пределах диалога. */
    Optional<Message> findByDialogIdAndId(UUID dialogId, UUID id);

    /** Возвращает первую реплику для повтора создания диалога. */
    Optional<Message> findFirstByDialogIdOrderByCreatedAtAscIdAsc(UUID dialogId);

    /** Возвращает последнюю USER-реплику для проверки завершённости предыдущего обмена. */
    Optional<Message> findFirstByDialogIdAndAuthorOrderByCreatedAtDescIdDesc(UUID dialogId, MessageAuthor author);

    /** Возвращает USER-реплики по времени и ID; присоединение BOT выполняет сервис. */
    List<Message> findByDialogIdAndAuthorOrderByCreatedAtAscIdAsc(UUID dialogId, MessageAuthor author);

    /** Возвращает последние завершённые USER с BOT, исключая ERROR-ответы. */
    @Query(value = """
            SELECT u.* FROM support_bot.message u
            JOIN support_bot.message b ON b.answer_to_id = u.id AND b.dialog_id = u.dialog_id
            WHERE u.dialog_id = :dialogId AND u.author = 'USER' AND b.author = 'BOT'
              AND b.answer_type <> 'ERROR'
            ORDER BY u.created_at DESC, u.id DESC
            LIMIT :limit
            """, nativeQuery = true)
    List<Message> findRecentHistoryUsers(@Param("dialogId") UUID dialogId, @Param("limit") int limit);
}
