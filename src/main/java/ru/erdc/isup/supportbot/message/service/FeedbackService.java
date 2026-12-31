package ru.erdc.isup.supportbot.message.service;

import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;
import ru.erdc.isup.supportbot.common.exception.DialogClosedException;
import ru.erdc.isup.supportbot.common.exception.RequestOperationException;
import ru.erdc.isup.supportbot.common.util.StringUtils;
import ru.erdc.isup.supportbot.message.dto.FeedbackReadDto;
import ru.erdc.isup.supportbot.message.dto.FeedbackUpdateDto;
import ru.erdc.isup.supportbot.message.enumeration.AnswerType;
import ru.erdc.isup.supportbot.message.enumeration.DialogStatus;
import ru.erdc.isup.supportbot.message.enumeration.MessageAuthor;
import ru.erdc.isup.supportbot.message.mapping.FeedbackMapper;
import ru.erdc.isup.supportbot.message.model.Dialog;
import ru.erdc.isup.supportbot.message.model.Feedback;
import ru.erdc.isup.supportbot.message.model.id.FeedbackId;
import ru.erdc.isup.supportbot.message.model.Message;
import ru.erdc.isup.supportbot.message.repository.DialogRepository;
import ru.erdc.isup.supportbot.message.repository.FeedbackRepository;
import ru.erdc.isup.supportbot.message.repository.MessageRepository;

/** Создаёт или изменяет единственную оценку собственного итогового BOT-ответа. */
@Service
@RequiredArgsConstructor
public class FeedbackService {
    private final MessageRepository messageRepository;
    private final DialogRepository dialogRepository;
    private final FeedbackRepository feedbackRepository;
    /** Преобразует оценку в DTO. */
    private final FeedbackMapper feedbackMapper;

    /** Выполняет идемпотентный PUT оценки с проверкой владельца, типа ответа и CLOSED. */
    @Transactional
    public FeedbackReadDto put(String ownerId, UUID messageId, FeedbackUpdateDto request) {
        Message message = messageRepository.findById(messageId)
                .orElseThrow(() -> new RequestOperationException(ErrorCode.FEEDBACK_NOT_FOUND));
        Dialog dialog = dialogRepository.findOwnedForUpdate(message.getDialogId(), ownerId)
                .orElseThrow(() -> new RequestOperationException(ErrorCode.FEEDBACK_NOT_FOUND));
        if (!validate(message)) {
            throw new RequestOperationException(ErrorCode.FEEDBACK_NOT_ALLOWED);
        }
        String comment = StringUtils.trimToNull(request.comment());
        FeedbackId id = new FeedbackId(messageId, ownerId);
        Feedback existing = feedbackRepository.findById(id).orElse(null);
        if (dialog.getStatus() == DialogStatus.CLOSED && (existing == null
                || existing.getRating() != request.rating()
                || !Objects.equals(existing.getComment(), comment))) {
            throw new DialogClosedException();
        }
        Feedback entity = existing == null
                ? Feedback.create(messageId, ownerId, request.rating(), comment) : existing;
        entity.update(request.rating(), comment);
        Feedback stored = feedbackRepository.saveAndFlush(entity);
        return feedbackMapper.toReadDto(stored);
    }

    /**
     * Проверяет допустимость оценки ответа.
     * @return true при выполнении условия, иначе false.
     */
    private boolean validate(Message message) {
        return message.getAuthor() == MessageAuthor.BOT
                && (message.getAnswerType() == AnswerType.AI && message.getAction() == Action.ANSWER
                || message.getAnswerType() == AnswerType.REFUSAL && message.getAction() == Action.REFUSE);
    }

}
