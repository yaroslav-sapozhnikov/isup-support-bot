package ru.erdc.isup.supportbot.message.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import ru.erdc.isup.supportbot.ai.prompt.PromptRegistry;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.exception.DialogInvariantException;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeChunkRepository;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeDocumentRepository;
import ru.erdc.isup.supportbot.knowledge.service.KnowledgeSearchService;
import ru.erdc.isup.supportbot.message.enumeration.MessageAuthor;
import ru.erdc.isup.supportbot.message.mapping.DialogMapper;
import ru.erdc.isup.supportbot.message.mapping.FeedbackMapper;
import ru.erdc.isup.supportbot.message.mapping.MessageMapper;
import ru.erdc.isup.supportbot.message.model.Dialog;
import ru.erdc.isup.supportbot.message.model.Message;
import ru.erdc.isup.supportbot.message.repository.DialogRepository;
import ru.erdc.isup.supportbot.message.repository.FeedbackRepository;
import ru.erdc.isup.supportbot.message.repository.MessageRepository;
import ru.erdc.isup.supportbot.message.repository.MessageSourceRepository;
import ru.erdc.isup.supportbot.request.service.DraftService;
import ru.erdc.isup.supportbot.request.service.RequestService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DialogServiceInvariantTest {
    @Mock private DialogRepository dialogRepository;
    @Mock private MessageRepository messageRepository;
    @Mock private MessageSourceRepository messageSourceRepository;
    @Mock private KnowledgeChunkRepository knowledgeChunkRepository;
    @Mock private KnowledgeDocumentRepository knowledgeDocumentRepository;
    @Mock private FeedbackRepository feedbackRepository;
    @Mock private RequestService requestService;
    @Mock private DialogMapper dialogMapper;
    @Mock private MessageMapper messageMapper;
    @Mock private FeedbackMapper feedbackMapper;
    @Mock private TransactionTemplate transactionTemplate;
    @Mock private AiProvider aiProvider;
    @Mock private SupportBotProperties properties;
    @Mock private IntentService intentService;
    @Mock private ConsultationService consultationService;
    @Mock private KnowledgeSearchService knowledgeService;
    @Mock private ScenarioStateMachine scenarioStateMachine;
    @Mock private PromptRegistry promptRegistry;
    @Mock private DraftService draftService;
    @InjectMocks private DialogService dialogService;

    @Test
    void firstNonUserMessageIsReportedInRussian() {
        String owner = "owner";
        UUID requestId = UUID.randomUUID();
        UUID dialogId = UUID.randomUUID();
        Dialog dialog = mock(Dialog.class);
        Message first = mock(Message.class);
        when(dialog.getId()).thenReturn(dialogId);
        when(first.getAuthor()).thenReturn(MessageAuthor.BOT);
        when(dialogRepository.findByOwnerKeycloakIdAndCreationRequestId(owner, requestId))
                .thenReturn(Optional.of(dialog));
        when(dialogRepository.findByCreationRequestForUpdate(owner, requestId))
                .thenReturn(Optional.of(dialog));
        when(messageRepository.findFirstByDialogIdOrderByCreatedAtAscIdAsc(dialogId))
                .thenReturn(Optional.of(first));
        when(transactionTemplate.execute(any())).thenAnswer(invocation ->
                invocation.getArgument(0, TransactionCallback.class).doInTransaction(null));

        DialogInvariantException exception = assertThrows(DialogInvariantException.class,
                () -> dialogService.createDialog(owner, requestId, "Текст"));

        assertEquals("Первая реплика диалога должна быть от пользователя", exception.getMessage());
    }

    @Test
    void missingBotAnswerIsReportedInRussian() {
        String owner = "owner";
        UUID dialogId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Dialog dialog = mock(Dialog.class);
        Message user = mock(Message.class);
        when(user.getId()).thenReturn(userId);
        when(user.getDialogId()).thenReturn(dialogId);
        when(dialogRepository.findByIdAndOwnerKeycloakId(dialogId, owner)).thenReturn(Optional.of(dialog));
        when(messageRepository.findByDialogIdAndAuthorOrderByCreatedAtAscIdAsc(dialogId, MessageAuthor.USER))
                .thenReturn(List.of(user));
        when(messageRepository.findByDialogIdAndAnswerToId(dialogId, userId)).thenReturn(Optional.empty());

        DialogInvariantException exception = assertThrows(DialogInvariantException.class,
                () -> dialogService.readDialog(owner, dialogId));

        assertEquals("У сообщения пользователя отсутствует ответ бота в том же диалоге", exception.getMessage());
    }
}
