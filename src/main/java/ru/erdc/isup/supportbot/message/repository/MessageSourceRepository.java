package ru.erdc.isup.supportbot.message.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.erdc.isup.supportbot.message.model.MessageSource;
import ru.erdc.isup.supportbot.message.model.id.MessageSourceId;

/** Чтение и сохранение проверенных источников конкретных BOT-ответов. */
public interface MessageSourceRepository extends JpaRepository<MessageSource, MessageSourceId> {

    /** Возвращает цитаты ответа в порядке их поискового ранга. */
    List<MessageSource> findByMessageIdOrderByRank(UUID messageId);
}
