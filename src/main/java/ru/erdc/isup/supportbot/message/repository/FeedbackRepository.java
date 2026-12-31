package ru.erdc.isup.supportbot.message.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.erdc.isup.supportbot.message.model.Feedback;
import ru.erdc.isup.supportbot.message.model.id.FeedbackId;

/** Доступ к оценкам по составному ключу сообщения и пользователя. */
public interface FeedbackRepository extends JpaRepository<Feedback, FeedbackId> {
}
