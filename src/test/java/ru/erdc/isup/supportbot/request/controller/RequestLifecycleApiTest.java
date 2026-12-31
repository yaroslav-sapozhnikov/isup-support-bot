package ru.erdc.isup.supportbot.request.controller;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.ai.exception.ProviderResponseException;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RequestConfirmation;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.common.exception.DialogClosedException;
import ru.erdc.isup.supportbot.message.dto.MessagePairReadDto;
import ru.erdc.isup.supportbot.message.enumeration.DialogStatus;
import ru.erdc.isup.supportbot.message.service.DialogService;
import ru.erdc.isup.supportbot.request.dto.RequestConfirmDto;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestUpdateDto;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;
import ru.erdc.isup.supportbot.request.service.RequestService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RequestLifecycleApiTest extends AbstractIntegrationTest {
    private static final String OWNER = "10000000-0000-4000-8000-0000000000d1";

    @Autowired
    private DialogService dialogs;
    @Autowired
    private RequestService requests;
    @Autowired
    private ScriptedAiProvider provider;
    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void cleanUp() {
        provider.reset();
        RequestTestFixtures.clean(jdbc, OWNER);
    }

    @Test
    void offerDoesNotCreateDraft() {
        MessagePairReadDto offer = offer(RequestType.BUG_REPORT);

        assertEquals(Action.OFFER_BUG_REPORT, offer.messages().get(1).action());
        assertTrue(offer.messages().get(1).text().contains("закрыта"));
        assertEquals(DialogStatus.ACTIVE, offer.dialog().status());
        assertTrue(dialogs.readDialog(OWNER, offer.dialog().dialogId()).request() == null);
        assertEquals(0, provider.draftCalls());
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.dialog WHERE id = ? AND awaiting_request_confirmation",
                Integer.class, offer.dialog().dialogId()));
    }

    @Test
    void confirmedCreatesOneDraftClosesAndAllowsManualEdit() {
        UUID dialogId = offer(RequestType.BUG_REPORT).dialog().dialogId();
        provider.scriptClassification(classification(Intent.BUG_REPORT, Action.DRAFT_BUG_REPORT,
                RequestConfirmation.CONFIRMED));
        provider.scriptDraft(new DraftResult(new RequestData("Сбой", "## Описание\nПустая страница"), "Stub"));
        MessagePairReadDto created = dialogs.sendMessage(OWNER, dialogId, "Да, оформляй");

        assertEquals(Action.DRAFT_BUG_REPORT, created.messages().get(1).action());
        assertEquals(DialogStatus.CLOSED, created.dialog().status());
        RequestReadDto draft = onlyRequest(dialogId);
        assertEquals(RequestStatus.FORMING, draft.status());
        assertEquals("Сбой", draft.title());
        assertEquals("## Описание\nПустая страница", draft.description());
        assertEquals(created.messages().getFirst().id(), draft.sourceMessageId());
        assertEquals(1, provider.draftCalls());

        RequestReadDto edited = requests.update(OWNER, draft.id(), new RequestUpdateDto(1, "Правка", "Текст"));
        assertEquals(2, edited.revision());
        assertEquals("Правка", edited.title());
        assertThrows(DialogClosedException.class,
                () -> dialogs.sendMessage(OWNER, dialogId, "Ещё сообщение"));

        assertEquals(1, provider.draftCalls());
        assertNotNull(dialogs.readDialog(OWNER, dialogId).request());
    }

    @Test
    void rejectedKeepsDialogActiveWithoutDraft() {
        UUID dialogId = offer(RequestType.ESCALATION).dialog().dialogId();
        provider.scriptClassification(classification(Intent.ESCALATION, Action.ANSWER,
                RequestConfirmation.REJECTED));

        MessagePairReadDto result = dialogs.sendMessage(OWNER, dialogId, "Нет, продолжим");

        assertEquals(Action.ANSWER, result.messages().get(1).action());
        assertEquals(DialogStatus.ACTIVE, result.dialog().status());
        assertTrue(dialogs.readDialog(OWNER, dialogId).request() == null);
        assertEquals(0, provider.draftCalls());
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.dialog WHERE id = ? AND awaiting_request_confirmation",
                Integer.class, dialogId));
    }

    @Test
    void unclearKeepsConfirmationStateWithoutDraft() {
        UUID dialogId = offer(RequestType.BUG_REPORT).dialog().dialogId();
        provider.scriptClassification(classification(Intent.BUG_REPORT, Action.ASK_CLARIFICATION,
                RequestConfirmation.UNCLEAR));

        MessagePairReadDto result = dialogs.sendMessage(OWNER, dialogId, "А что именно закроется?");

        assertEquals(Action.ASK_CLARIFICATION, result.messages().get(1).action());
        assertEquals(DialogStatus.ACTIVE, result.dialog().status());
        assertEquals(0, provider.draftCalls());
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.dialog WHERE id = ? AND awaiting_request_confirmation",
                Integer.class, dialogId));
    }

    @Test
    void providerFailureKeepsDialogActiveAndAllowsRetry() {
        UUID dialogId = offer(RequestType.BUG_REPORT).dialog().dialogId();
        provider.scriptClassification(classification(Intent.BUG_REPORT, Action.DRAFT_BUG_REPORT,
                RequestConfirmation.CONFIRMED));
        provider.scriptDraftError(ProviderErrorCode.PROVIDER_UNAVAILABLE);

        assertThrows(ProviderResponseException.class,
                () -> dialogs.sendMessage(OWNER, dialogId, "Да"));

        assertEquals(DialogStatus.ACTIVE, dialogs.readDialog(OWNER, dialogId).dialog().status());
        assertTrue(dialogs.readDialog(OWNER, dialogId).request() == null);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.dialog WHERE id = ? AND awaiting_request_confirmation",
                Integer.class, dialogId));

        provider.scriptClassification(classification(Intent.BUG_REPORT, Action.DRAFT_BUG_REPORT,
                RequestConfirmation.CONFIRMED));
        provider.scriptDraft(new DraftResult(new RequestData("Сбой", "Описание"), "Stub"));
        MessagePairReadDto retried = dialogs.sendMessage(OWNER, dialogId, "Да, повторите");
        assertEquals(DialogStatus.CLOSED, retried.dialog().status());
        assertNotNull(dialogs.readDialog(OWNER, dialogId).request());
        assertEquals(2, provider.draftCalls());
    }

    @Test
    void threeFailuresOnlyOfferEscalation() {
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ASK_CLARIFICATION,
                ClarificationResult.NOT_APPLICABLE, RequestConfirmation.NOT_APPLICABLE));
        UUID dialogId = dialogs.createDialog(OWNER, UUID.randomUUID(), "Не понятен вопрос").dialog().dialogId();
        failedClarification(dialogId, "Первый отказ");
        failedClarification(dialogId, "Второй отказ");
        MessagePairReadDto offer = failedClarification(dialogId, "Третий отказ");

        assertEquals(Action.OFFER_ESCALATION, offer.messages().get(1).action());
        assertEquals(DialogStatus.ACTIVE, offer.dialog().status());
        assertEquals(0, provider.draftCalls());
        assertTrue(dialogs.readDialog(OWNER, dialogId).request() == null);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.dialog WHERE id = ? AND awaiting_request_confirmation "
                        + "AND scenario_intent = 'ESCALATION'", Integer.class, dialogId));
    }

    private MessagePairReadDto offer(RequestType type) {
        Intent intent = type == RequestType.BUG_REPORT ? Intent.BUG_REPORT : Intent.ESCALATION;
        Action action = type == RequestType.BUG_REPORT ? Action.DRAFT_BUG_REPORT : Action.DRAFT_ESCALATION;
        provider.scriptClassification(classification(intent, action, RequestConfirmation.NOT_APPLICABLE));
        return dialogs.createDialog(OWNER, UUID.randomUUID(), "Нужно оформить обращение");
    }

    private MessagePairReadDto failedClarification(UUID dialogId, String text) {
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ASK_CLARIFICATION,
                ClarificationResult.FAILED, RequestConfirmation.NOT_APPLICABLE));
        return dialogs.sendMessage(OWNER, dialogId, text);
    }

    private RequestReadDto onlyRequest(UUID dialogId) {
        assertNotNull(dialogs.readDialog(OWNER, dialogId).request());
        return dialogs.readDialog(OWNER, dialogId).request();
    }

    private ClassificationResult classification(Intent intent, Action action, RequestConfirmation confirmation) {
        return classification(intent, action, ClarificationResult.NOT_APPLICABLE, confirmation);
    }

    private ClassificationResult classification(Intent intent, Action action, ClarificationResult clarification,
                                                RequestConfirmation confirmation) {
        return new ClassificationResult(intent, BigDecimal.ONE, action, null,
                action == Action.ASK_CLARIFICATION ? "Подтвердите создание обращения?" : null,
                clarification, confirmation, null, "Stub");
    }
}
