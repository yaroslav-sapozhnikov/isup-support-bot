package ru.erdc.isup.supportbot.message.service;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.RequestConfirmation;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.common.enumeration.ScenarioStatus;
import ru.erdc.isup.supportbot.message.enumeration.ScenarioAction;
import ru.erdc.isup.supportbot.message.model.record.ScenarioTransition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioStateMachineTest {
    private final ScenarioStateMachine machine = new ScenarioStateMachine();

    static Stream<Arguments> allTransitions() {
        return Arrays.stream(ScenarioStatus.values())
                .flatMap(status -> Arrays.stream(ScenarioAction.values())
                        .map(action -> Arguments.of(status, action)));
    }

    @ParameterizedTest
    @MethodSource("allTransitions")
    void onlyDeclaredSourceStatusesAreAllowed(ScenarioStatus status, ScenarioAction action) {
        Intent intent = action == ScenarioAction.CONFIRM_ESCALATION ? Intent.ESCALATION : Intent.BUG_REPORT;
        ScenarioState previous = state(status, intent, 1);

        if (action.sourceStatuses().contains(status)) {
            ScenarioTransition transition = machine.apply(previous, action);
            assertEquals(action.targetStatus(), transition.state().status());
            assertEquals(action.action(), transition.action());
        } else {
            assertThrows(IllegalStateException.class, () -> machine.apply(previous, action));
        }
    }

    @Test
    void firstAskStartsZeroFailureSeries() {
        ScenarioTransition transition = machine.apply(initial(), classification(Intent.CLARIFICATION,
                ClarificationResult.NOT_APPLICABLE), Action.ASK_CLARIFICATION);

        assertEquals(Action.ASK_CLARIFICATION, transition.action());
        assertEquals(ScenarioStatus.AWAITING_CLARIFICATION, transition.state().status());
        assertEquals(0, transition.state().clarificationFailures());
    }

    @Test
    void thirdFailedAnswerOnlyOffersEscalation() {
        ScenarioState state = machine.apply(initial(), classification(Intent.CONSULTATION,
                ClarificationResult.NOT_APPLICABLE), Action.ASK_CLARIFICATION).state();
        state = machine.apply(state, classification(Intent.CLARIFICATION, ClarificationResult.FAILED),
                Action.ASK_CLARIFICATION).state();
        state = machine.apply(state, classification(Intent.CLARIFICATION, ClarificationResult.FAILED),
                Action.ASK_CLARIFICATION).state();

        ScenarioTransition third = machine.apply(state, classification(Intent.CLARIFICATION,
                ClarificationResult.FAILED), Action.ASK_CLARIFICATION);

        assertEquals(Action.OFFER_ESCALATION, third.action());
        assertEquals(Intent.ESCALATION, third.state().scenarioIntent());
        assertEquals(ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, third.state().status());
        assertEquals(0, third.state().clarificationFailures());
    }

    @Test
    void draftIntentBecomesOfferUntilExplicitConfirmation() {
        ScenarioTransition bug = machine.apply(initial(), classification(Intent.BUG_REPORT,
                ClarificationResult.NOT_APPLICABLE), Action.DRAFT_BUG_REPORT);
        ScenarioTransition escalation = machine.apply(initial(), classification(Intent.ESCALATION,
                ClarificationResult.NOT_APPLICABLE), Action.DRAFT_ESCALATION);

        assertEquals(Action.OFFER_BUG_REPORT, bug.action());
        assertEquals(ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, bug.state().status());
        assertEquals(Action.OFFER_ESCALATION, escalation.action());
        assertEquals(ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, escalation.state().status());
    }

    @Test
    void actualDraftClearsConfirmationState() {
        ScenarioState previous = state(ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, Intent.BUG_REPORT, 0);

        ScenarioTransition transition = machine.afterDraft(previous, RequestType.BUG_REPORT);

        assertEquals(Action.DRAFT_BUG_REPORT, transition.action());
        assertEquals(Intent.BUG_REPORT, transition.state().scenarioIntent());
        assertEquals(ScenarioStatus.IDLE, transition.state().status());
    }

    @Test
    void draftTypeMustMatchOfferedIntent() {
        ScenarioState previous = state(ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, Intent.ESCALATION, 0);

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> machine.afterDraft(previous, RequestType.BUG_REPORT));

        assertEquals("Тип обращения не совпадает с предложенным сценарием", exception.getMessage());
        assertEquals(ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, previous.status());
    }

    @Test
    void transitionInputErrorIsReportedInRussian() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> machine.apply(null, ScenarioAction.CONFIRM_BUG_REPORT));

        assertEquals("Данные перехода сценария обязательны", exception.getMessage());
    }

    @Test
    void rejectionClearsScenario() {
        ScenarioState previous = state(ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, Intent.BUG_REPORT, 0);

        ScenarioTransition transition = machine.afterRejection(previous);

        assertEquals(Action.ANSWER, transition.action());
        assertNull(transition.state().scenarioIntent());
        assertEquals(ScenarioStatus.IDLE, transition.state().status());
        assertEquals(0, transition.state().clarificationFailures());
    }

    @Test
    void unclearAnswerKeepsConfirmationState() {
        ScenarioState previous = state(ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, Intent.ESCALATION, 0);

        ScenarioTransition transition = machine.afterUnclear(previous);

        assertEquals(Action.ASK_CLARIFICATION, transition.action());
        assertEquals(previous, transition.state());
    }

    @Test
    void generationRefusalKeepsConfirmationState() {
        ScenarioState previous = state(ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, Intent.BUG_REPORT, 0);

        ScenarioTransition transition = machine.afterGenerationRefusal(previous);

        assertEquals(Action.REFUSE, transition.action());
        assertEquals(previous, transition.state());
    }

    @Test
    void resolvedAnswerResetsSeriesBeforeNextAsk() {
        ScenarioState previous = new ScenarioState(Intent.BUG_REPORT, true, false, 2);

        ScenarioTransition transition = machine.apply(previous, classification(Intent.BUG_REPORT,
                ClarificationResult.RESOLVED), Action.ASK_CLARIFICATION);

        assertEquals(Action.ASK_CLARIFICATION, transition.action());
        assertEquals(ScenarioStatus.AWAITING_CLARIFICATION, transition.state().status());
        assertEquals(0, transition.state().clarificationFailures());
    }

    private ScenarioState initial() {
        return new ScenarioState(null, false, false, 0);
    }

    private ScenarioState state(ScenarioStatus status, Intent intent, int failures) {
        return new ScenarioState(intent, status == ScenarioStatus.AWAITING_CLARIFICATION,
                status == ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, failures);
    }

    private ClassificationResult classification(Intent intent, ClarificationResult clarificationResult) {
        return new ClassificationResult(intent, BigDecimal.ONE, Action.ASK_CLARIFICATION, null,
                "Вопрос?", clarificationResult, RequestConfirmation.NOT_APPLICABLE, null, "Stub");
    }
}
