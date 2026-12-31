package ru.erdc.isup.supportbot.message.service;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.exception.ProviderResponseException;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.model.record.DialogHistoryPair;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.ai.model.record.SearchCandidate;
import ru.erdc.isup.supportbot.ai.model.record.ValidatedSource;
import ru.erdc.isup.supportbot.ai.prompt.PromptBundle;
import ru.erdc.isup.supportbot.ai.prompt.PromptRegistry;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.enumeration.RequestConfirmation;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.common.exception.DialogClosedException;
import ru.erdc.isup.supportbot.common.exception.DialogInvariantException;
import ru.erdc.isup.supportbot.common.exception.DialogNotFoundException;
import ru.erdc.isup.supportbot.common.exception.DialogOperationException;
import ru.erdc.isup.supportbot.common.exception.RequestIdConflictException;
import ru.erdc.isup.supportbot.knowledge.model.record.KnowledgeSearchResult;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeChunkRepository;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeDocumentRepository;
import ru.erdc.isup.supportbot.knowledge.service.KnowledgeSearchService;
import ru.erdc.isup.supportbot.message.dto.DialogDetailsReadDto;
import ru.erdc.isup.supportbot.message.dto.DialogListReadDto;
import ru.erdc.isup.supportbot.message.dto.DialogReadDto;
import ru.erdc.isup.supportbot.message.dto.FeedbackReadDto;
import ru.erdc.isup.supportbot.message.dto.MessagePairReadDto;
import ru.erdc.isup.supportbot.message.dto.MessageReadDto;
import ru.erdc.isup.supportbot.message.dto.MessageSourceReadDto;
import ru.erdc.isup.supportbot.message.enumeration.DialogStatus;
import ru.erdc.isup.supportbot.message.enumeration.MessageAuthor;
import ru.erdc.isup.supportbot.message.mapping.DialogMapper;
import ru.erdc.isup.supportbot.message.mapping.FeedbackMapper;
import ru.erdc.isup.supportbot.message.mapping.MessageMapper;
import ru.erdc.isup.supportbot.message.model.Dialog;
import ru.erdc.isup.supportbot.message.model.Message;
import ru.erdc.isup.supportbot.message.model.MessageSource;
import ru.erdc.isup.supportbot.message.model.id.FeedbackId;
import ru.erdc.isup.supportbot.message.model.record.BotResponse;
import ru.erdc.isup.supportbot.message.model.record.ConsultationOutcome;
import ru.erdc.isup.supportbot.message.model.record.PreparedMessage;
import ru.erdc.isup.supportbot.message.model.record.SavedMessagePair;
import ru.erdc.isup.supportbot.message.model.record.ScenarioTransition;
import ru.erdc.isup.supportbot.message.repository.DialogRepository;
import ru.erdc.isup.supportbot.message.repository.FeedbackRepository;
import ru.erdc.isup.supportbot.message.repository.MessageRepository;
import ru.erdc.isup.supportbot.message.repository.MessageSourceRepository;
import ru.erdc.isup.supportbot.request.model.Request;
import ru.erdc.isup.supportbot.request.model.record.DraftGeneration;
import ru.erdc.isup.supportbot.request.service.DraftService;
import ru.erdc.isup.supportbot.request.service.RequestService;

/**
 * Координирует диалог и выполняет подготовку и финализацию в коротких транзакциях,
 * чтобы не удерживать соединение и блокировки БД во время вызова Cloud.
 */
@Service
@RequiredArgsConstructor
public class DialogService {
    private static final String OUT_OF_SCOPE_TEXT =
            "Я консультирую по ИСУП и загруженным инструкциям. По другим темам обратитесь в подходящий канал поддержки.";

    private final DialogRepository dialogRepository;
    private final MessageRepository messageRepository;
    private final MessageSourceRepository messageSourceRepository;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final KnowledgeDocumentRepository knowledgeDocumentRepository;
    private final FeedbackRepository feedbackRepository;
    private final RequestService requestService;
    private final DialogMapper dialogMapper;
    private final MessageMapper messageMapper;
    private final FeedbackMapper feedbackMapper;
    private final TransactionTemplate transactionTemplate;
    private final AiProvider aiProvider;
    private final SupportBotProperties properties;
    private final IntentService intentService;
    private final ConsultationService consultationService;
    private final KnowledgeSearchService knowledgeSearchService;
    private final ScenarioStateMachine scenarioStateMachine;
    private final PromptRegistry promptRegistry;
    private final DraftService draftService;
    private final ConcurrentMap<UUID, ActiveOperation> activeDialogs = new ConcurrentHashMap<>();

    /** Создаёт диалог либо возвращает исходную пару по ключу создания. */
    public MessagePairReadDto createDialog(String ownerId, UUID requestId, String rawText) {
        String text = rawText.trim();
        Dialog existing = dialogRepository.findByOwnerKeycloakIdAndCreationRequestId(ownerId, requestId).orElse(null);
        if (existing != null) {
            return createRegistered(existing.getId(), ownerId, requestId, text);
        }
        UUID candidateId = UUID.randomUUID();
        ActiveOperation candidateOperation = register(candidateId);
        UUID dialogId;
        try {
            Instant receivedAt = Instant.now();
            dialogId = inTransaction(() -> {
                dialogRepository.insertIfAbsent(candidateId, ownerId, requestId, title(text), receivedAt);
                return dialogRepository.findByCreationRequestForUpdate(ownerId, requestId)
                        .orElseThrow(DialogNotFoundException::new).getId();
            });
        } catch (RuntimeException exception) {
            release(candidateId, candidateOperation);
            throw exception;
        }
        if (!candidateId.equals(dialogId)) {
            release(candidateId, candidateOperation);
            return createRegistered(dialogId, ownerId, requestId, text);
        }
        return createRegistered(dialogId, candidateOperation, ownerId, requestId, text);
    }

    private MessagePairReadDto createRegistered(UUID dialogId, String ownerId, UUID requestId, String text) {
        ActiveOperation operation = register(dialogId);
        return createRegistered(dialogId, operation, ownerId, requestId, text);
    }

    private MessagePairReadDto createRegistered(UUID dialogId, ActiveOperation operation,
                                                String ownerId, UUID requestId, String text) {
        try {
            CreationPreparation preparation = inTransaction(() -> prepareCreation(ownerId, requestId, text));
            return preparation.replay() == null
                    ? complete(preparation.prepared()) : saved(preparation.replay());
        } finally {
            release(dialogId, operation);
        }
    }

    /** Принимает сообщение после завершения предыдущей пары и отклоняет параллельную отправку. */
    public MessagePairReadDto sendMessage(String ownerId, UUID dialogId, String rawText) {
        dialogRepository.findByIdAndOwnerKeycloakId(dialogId, ownerId).orElseThrow(DialogNotFoundException::new);
        ActiveOperation operation = register(dialogId);
        try {
            PreparedMessage prepared = inTransaction(() -> prepareMessage(ownerId, dialogId, rawText.trim()));
            return complete(prepared);
        } finally {
            release(dialogId, operation);
        }
    }

    /** Возвращает все диалоги владельца по убыванию последней активности и ID. */
    @Transactional(readOnly = true)
    public DialogListReadDto listDialogs(String ownerId) {
        return new DialogListReadDto(dialogRepository.findByOwnerKeycloakIdOrderByLastActivityAtDescIdDesc(ownerId)
                .stream().map(dialogMapper::toReadDto).toList());
    }

    /** Возвращает доступный владельцу диалог с завершёнными парами и обращением. */
    @Transactional(readOnly = true)
    public DialogDetailsReadDto readDialog(String ownerId, UUID dialogId) {
        Dialog dialog = findOwned(dialogId, ownerId);
        List<MessageReadDto> messages = messageRepository
                .findByDialogIdAndAuthorOrderByCreatedAtAscIdAsc(dialogId, MessageAuthor.USER)
                .stream().flatMap(user -> completedPair(user).stream()).toList();
        return new DialogDetailsReadDto(dialogMapper.toReadDto(dialog), messages, requestService.readOwned(dialogId));
    }

    /** Закрывает свободный диалог; повтор сохраняет первоначальный closedAt. */
    public DialogReadDto closeDialog(String ownerId, UUID dialogId) {
        dialogRepository.findByIdAndOwnerKeycloakId(dialogId, ownerId).orElseThrow(DialogNotFoundException::new);
        ActiveOperation operation = register(dialogId);
        try {
            return inTransaction(() -> {
                Dialog dialog = dialogRepository.findOwnedForUpdate(dialogId, ownerId)
                        .orElseThrow(DialogNotFoundException::new);
                if (dialog.getStatus() == DialogStatus.ACTIVE) {
                    dialog.close(Instant.now().truncatedTo(ChronoUnit.MICROS));
                    dialog = dialogRepository.saveAndFlush(dialog);
                }
                return dialogMapper.toReadDto(dialog);
            });
        } finally {
            release(dialogId, operation);
        }
    }

    /** Возвращает полную историю диалога для подтверждённой Admin-записи. */
    @Transactional(readOnly = true)
    public List<MessageReadDto> readMessagesForAdmin(UUID dialogId) {
        return messageRepository.findByDialogIdAndAuthorOrderByCreatedAtAscIdAsc(dialogId, MessageAuthor.USER)
                .stream().flatMap(user -> completedPair(user).stream()).toList();
    }

    private CreationPreparation prepareCreation(String ownerId, UUID requestId, String text) {
        Dialog dialog = dialogRepository.findByCreationRequestForUpdate(ownerId, requestId)
                .orElseThrow(DialogNotFoundException::new);
        Message first = messageRepository.findFirstByDialogIdOrderByCreatedAtAscIdAsc(dialog.getId()).orElse(null);
        if (first != null) {
            if (first.getAuthor() != MessageAuthor.USER) {
                throw new DialogInvariantException("Первая реплика диалога должна быть от пользователя");
            }
            requireSameText(first, text);
            return new CreationPreparation(null, savedOutcome(dialog, first));
        }
        requireActive(dialog);
        return new CreationPreparation(prepare(dialog, text, dialog.getStartedAt()), null);
    }

    private PreparedMessage prepareMessage(String ownerId, UUID dialogId, String text) {
        Dialog dialog = dialogRepository.findOwnedForUpdate(dialogId, ownerId)
                .orElseThrow(DialogNotFoundException::new);
        requireActive(dialog);
        messageRepository.findFirstByDialogIdAndAuthorOrderByCreatedAtDescIdDesc(dialogId, MessageAuthor.USER)
                .ifPresent(lastUser -> messageRepository.findByDialogIdAndAnswerToId(dialogId, lastUser.getId())
                        .orElseThrow(() -> new DialogInvariantException("У последнего сообщения пользователя отсутствует ответ бота")));
        return prepare(dialog, text, Instant.now());
    }

    private PreparedMessage prepare(Dialog dialog, String text, Instant receivedAt) {
        ScenarioState previousState = new ScenarioState(dialog.getScenarioIntent(), dialog.isAwaitingClarification(),
                dialog.isAwaitingRequestConfirmation(), dialog.getClarificationFailures());
        return new PreparedMessage(dialog.getId(), text, receivedAt, Instant.now(), previousState, history(dialog.getId()));
    }

    private MessagePairReadDto complete(PreparedMessage prepared) {
        BotResponse response = botResponse(prepared);
        return saved(inTransaction(() -> finalize(prepared, response)));
    }

    private BotResponse botResponse(PreparedMessage prepared) {
        try {
            return consultation(prepared);
        } catch (ProviderException exception) {
            return BotResponse.error(exception.errorCode());
        }
    }

    private SavedMessagePair finalize(PreparedMessage prepared, BotResponse response) {
        Dialog dialog = dialogRepository.findByIdForUpdate(prepared.dialogId())
                .orElseThrow(DialogNotFoundException::new);
        Message user = messageRepository.save(Message.user(dialog.getId(), prepared.text(), prepared.receivedAt()));
        PromptBundle prompt = response.promptBundle();
        Message bot = Message.bot(dialog.getId(), user.getId(), response.text(), Instant.now(), response.answerType(),
                response.intent(), response.confidence(), response.action(), response.chatModel(),
                prompt == null ? null : prompt.version(), prompt == null ? null : prompt.checksum(),
                response.knowledgeDocumentIds(), response.refusalReason(), response.errorCode());
        bot = messageRepository.saveAndFlush(bot);
        for (ValidatedSource validated : response.sources()) {
            SearchCandidate candidate = validated.candidate();
            messageSourceRepository.save(new MessageSource(bot.getId(), candidate.chunkId(), candidate.rank(),
                    java.math.BigDecimal.valueOf(candidate.similarity()), validated.quote()));
        }
        Request createdRequest = response.draftGeneration() == null ? null
                : requestService.createGenerated(dialog, response.draftGeneration(), user);
        if (response.transition() != null) {
            ScenarioState state = response.transition().state();
            dialog.applyScenario(state.scenarioIntent(), state.awaitingClarification(),
                    state.awaitingRequestConfirmation(), state.clarificationFailures());
        }
        if (createdRequest != null && dialog.getStatus() == DialogStatus.ACTIVE) {
            dialog.close(bot.getCreatedAt());
        }
        dialogRepository.flush();
        dialogRepository.updateLastActivity(dialog.getId(), bot.getCreatedAt());
        return savedOutcome(findOwned(dialog.getId(), null), findUserMessage(dialog.getId(), user.getId()));
    }

    private BotResponse consultation(PreparedMessage prepared) {
        DialogAiContext context = new DialogAiContext(prepared.history(), prepared.previousState(), prepared.text());
        ClassificationResult classification = intentService.classify(context, remaining(prepared));
        if (prepared.previousState().awaitingRequestConfirmation()) {
            return confirmation(prepared, classification);
        }
        if (prepared.previousState().awaitingClarification()
                && classification.clarificationResult() == ClarificationResult.FAILED) {
            return failedClarification(prepared, classification);
        }
        Action proposedAction = classification.action();
        ConsultationOutcome consultation = null;
        String responseChatModel = classification.chatModel();
        RefusalReason refusalReason = classification.refusalReason();
        String text;
        if (proposedAction == Action.ANSWER) {
            if (properties.getKnowledge().isEnabled()) {
                KnowledgeSearchResult search = knowledgeSearchService.search(classification.searchQuery(), remaining(prepared));
                consultation = consultationService.answer(context, search, remaining(prepared));
            } else {
                consultation = consultationService.answerWithoutKnowledge(context, remaining(prepared));
            }
            proposedAction = consultation.action();
            text = consultation.text();
            responseChatModel = consultation.chatModel();
            refusalReason = consultation.refusalReason();
        } else if ((classification.intent() == Intent.BUG_REPORT || classification.intent() == Intent.ESCALATION)
                && proposedAction == Action.ASK_CLARIFICATION && !intentService.isConfident(classification)) {
            text = classification.clarificationQuestion();
        } else if (classification.intent() == Intent.BUG_REPORT || classification.intent() == Intent.ESCALATION) {
            RequestType type = requestType(classification.intent());
            text = proposedAction == Action.ASK_CLARIFICATION
                    ? classification.clarificationQuestion() : offerText(type);
        } else {
            text = switch (proposedAction) {
                case ASK_CLARIFICATION -> classification.clarificationQuestion();
                case REFUSE -> OUT_OF_SCOPE_TEXT;
                default -> throw new IllegalStateException("Для действия не найден обработчик генерации");
            };
        }
        ScenarioTransition transition = scenarioStateMachine.apply(
                prepared.previousState(), classification, proposedAction);
        return BotResponse.success(text, classification.intent(), classification.confidence(), transition.action(),
                responseChatModel, promptRegistry.bundle(),
                consultation == null ? List.of() : consultation.knowledgeDocumentIds(), refusalReason,
                consultation == null ? List.of() : consultation.sources(), transition, null);
    }

    private BotResponse confirmation(PreparedMessage prepared, ClassificationResult classification) {
        RequestType type = requestType(prepared.previousState().scenarioIntent());
        if (classification.requestConfirmation() == RequestConfirmation.CONFIRMED
                && intentService.isConfident(classification)) {
            DialogAiContext context = new DialogAiContext(prepared.history(), prepared.previousState(), prepared.text());
            DraftGeneration draft = draftService.generate(context, type, remaining(prepared));
            ScenarioTransition transition = draft.data() == null
                    ? scenarioStateMachine.afterGenerationRefusal(prepared.previousState())
                    : scenarioStateMachine.afterDraft(prepared.previousState(), type);
            return BotResponse.success(draft.text(), classification.intent(), classification.confidence(),
                    transition.action(), draft.chatModel(), promptRegistry.bundle(), List.of(), draft.refusalReason(),
                    List.of(), transition, draft);
        }
        if (classification.requestConfirmation() == RequestConfirmation.REJECTED) {
            ScenarioTransition transition = scenarioStateMachine.afterRejection(prepared.previousState());
            return BotResponse.success("Хорошо, продолжим обсуждение. Обращение не создаётся.",
                    classification.intent(), classification.confidence(), transition.action(), classification.chatModel(),
                    promptRegistry.bundle(), List.of(), null, List.of(), transition, null);
        }
        ScenarioTransition transition = scenarioStateMachine.afterUnclear(prepared.previousState());
        return BotResponse.success(classification.clarificationQuestion(), classification.intent(),
                classification.confidence(), transition.action(), classification.chatModel(), promptRegistry.bundle(),
                List.of(), null, List.of(), transition, null);
    }

    private BotResponse failedClarification(PreparedMessage prepared, ClassificationResult classification) {
        ScenarioTransition transition = scenarioStateMachine.apply(
                prepared.previousState(), classification, classification.action());
        String text = transition.action() == Action.OFFER_ESCALATION
                ? offerText(RequestType.ESCALATION) : classification.clarificationQuestion();
        return BotResponse.success(text, classification.intent(), classification.confidence(), transition.action(),
                classification.chatModel(), promptRegistry.bundle(), List.of(), null, List.of(), transition, null);
    }

    private List<DialogHistoryPair> history(UUID dialogId) {
        List<Message> users = messageRepository.findRecentHistoryUsers(
                dialogId, properties.getDialog().getHistoryPairs());
        List<DialogHistoryPair> result = new ArrayList<>();
        for (int index = users.size() - 1; index >= 0; index--) {
            Message user = users.get(index);
            Message bot = messageRepository.findByDialogIdAndAnswerToId(dialogId, user.getId())
                    .orElseThrow(() -> new DialogInvariantException("В завершённой паре истории отсутствует ответ бота"));
            result.add(new DialogHistoryPair(user.getText(), bot.getText()));
        }
        return List.copyOf(result);
    }

    private SavedMessagePair savedOutcome(Dialog dialog, Message user) {
        Message bot = messageRepository.findByDialogIdAndAnswerToId(dialog.getId(), user.getId())
                .orElseThrow(() -> new DialogInvariantException("У сообщения пользователя отсутствует ответ бота"));
        MessagePairReadDto completedPair = new MessagePairReadDto(dialogMapper.toReadDto(dialog),
                List.of(message(user), message(bot)));
        return new SavedMessagePair(completedPair, bot.getErrorCode());
    }

    private List<MessageReadDto> completedPair(Message user) {
        Message bot = messageRepository.findByDialogIdAndAnswerToId(user.getDialogId(), user.getId())
                .orElseThrow(() -> new DialogInvariantException("У сообщения пользователя отсутствует ответ бота в том же диалоге"));
        return List.of(message(user), message(bot));
    }

    private MessageReadDto message(Message message) {
        return messageMapper.toReadDto(message, sources(message), feedback(message));
    }

    private FeedbackReadDto feedback(Message message) {
        if (message.getAuthor() != MessageAuthor.BOT) {
            return null;
        }
        Dialog dialog = dialogRepository.findById(message.getDialogId()).orElseThrow(DialogNotFoundException::new);
        return feedbackRepository.findById(new FeedbackId(message.getId(), dialog.getOwnerKeycloakId()))
                .map(feedbackMapper::toReadDto).orElse(null);
    }

    private List<MessageSourceReadDto> sources(Message message) {
        if (message.getAuthor() != MessageAuthor.BOT) {
            return List.of();
        }
        return messageSourceRepository.findByMessageIdOrderByRank(message.getId()).stream().map(source -> {
            var chunk = knowledgeChunkRepository.findById(source.getChunkId())
                    .orElseThrow(() -> new DialogInvariantException("Фрагмент источника не найден"));
            var document = knowledgeDocumentRepository.findById(chunk.getDocumentId())
                    .orElseThrow(() -> new DialogInvariantException("Документ источника не найден"));
            return messageMapper.toReadDto(source, document, chunk);
        }).toList();
    }

    private Message findUserMessage(UUID dialogId, UUID userId) {
        return messageRepository.findByDialogIdAndId(dialogId, userId)
                .orElseThrow(() -> new DialogInvariantException("В диалоге отсутствует сохранённое сообщение пользователя"));
    }

    private Dialog findOwned(UUID dialogId, String ownerId) {
        return ownerId == null ? dialogRepository.findById(dialogId).orElseThrow(DialogNotFoundException::new)
                : dialogRepository.findByIdAndOwnerKeycloakId(dialogId, ownerId)
                        .orElseThrow(DialogNotFoundException::new);
    }

    private ActiveOperation register(UUID dialogId) {
        ActiveOperation operation = new ActiveOperation();
        if (activeDialogs.putIfAbsent(dialogId, operation) != null) {
            throw new DialogOperationException(ErrorCode.DIALOG_BUSY);
        }
        return operation;
    }

    private void release(UUID dialogId, ActiveOperation operation) {
        activeDialogs.remove(dialogId, operation);
    }

    private void requireActive(Dialog dialog) {
        if (dialog.getStatus() == DialogStatus.CLOSED) {
            throw new DialogClosedException();
        }
    }

    private void requireSameText(Message user, String text) {
        if (!user.getText().equals(text)) {
            throw new RequestIdConflictException();
        }
    }

    private String offerText(RequestType type) {
        String subject = type == RequestType.BUG_REPORT ? "баг-репорт" : "обращение специалисту";
        return "Похоже, нужно оформить " + subject + ". Подтвердите создание черновика текстовым сообщением. "
                + "После согласия переписка будет закрыта, но черновик останется доступным "
                + "для редактирования и отправки на рассмотрение.";
    }

    private RequestType requestType(Intent intent) {
        return intent == Intent.BUG_REPORT ? RequestType.BUG_REPORT : RequestType.ESCALATION;
    }

    private Duration remaining(PreparedMessage prepared) {
        Duration remaining = Duration.between(Instant.now(),
                prepared.startedAt().plus(properties.getAi().getOperationTimeout()));
        if (remaining.isNegative() || remaining.isZero()) {
            return Duration.ZERO;
        }
        return remaining.compareTo(properties.getAi().getReadTimeout()) < 0
                ? remaining : properties.getAi().getReadTimeout();
    }

    private MessagePairReadDto saved(SavedMessagePair outcome) {
        if (outcome.errorCode() != null) {
            throw new ProviderResponseException(outcome.errorCode(), outcome.completedPair().dialog().dialogId());
        }
        return outcome.completedPair();
    }

    private String title(String text) {
        int codePoints = Math.min(80, text.codePointCount(0, text.length()));
        return text.substring(0, text.offsetByCodePoints(0, codePoints));
    }

    private <T> T inTransaction(Supplier<T> operation) {
        return Objects.requireNonNull(transactionTemplate.execute(status -> operation.get()));
    }

    private record CreationPreparation(PreparedMessage prepared, SavedMessagePair replay) { }
    private record ActiveOperation() { }
}
