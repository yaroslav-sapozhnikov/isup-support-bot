package ru.erdc.isup.supportbot.message.service;

import org.springframework.stereotype.Service;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.common.enumeration.ScenarioStatus;
import ru.erdc.isup.supportbot.message.enumeration.ScenarioAction;
import ru.erdc.isup.supportbot.message.model.record.ScenarioTransition;

/** Применяет декларативные переходы диалога и параметрические правила уточнений. */
@Service
public class ScenarioStateMachine {

    /** Применяет классификацию к обычному сценарию; DRAFT становится только предложением. */
    public ScenarioTransition apply(ScenarioState previous, ClassificationResult classification, Action proposedAction) {
        if (previous == null || classification == null || proposedAction == null) {
            throw new IllegalArgumentException("Данные перехода сценария обязательны");
        }
        if (previous.awaitingClarification()
                && classification.clarificationResult() == ClarificationResult.FAILED) {
            int failures = previous.clarificationFailures() + 1;
            ScenarioAction event = failures >= 3
                    ? ScenarioAction.ESCALATE_AFTER_FAILURES : ScenarioAction.FAILED_CLARIFICATION_RETRY;
            return transition(previous, event, previous.scenarioIntent(), failures);
        }
        ScenarioAction event = switch (proposedAction) {
            case ASK_CLARIFICATION -> ScenarioAction.ASK_CLARIFICATION;
            case DRAFT_BUG_REPORT, OFFER_BUG_REPORT -> ScenarioAction.OFFER_BUG_REPORT;
            case DRAFT_ESCALATION, OFFER_ESCALATION -> ScenarioAction.OFFER_ESCALATION;
            case ANSWER -> ScenarioAction.ANSWER;
            case REFUSE -> ScenarioAction.REFUSE;
        };
        Intent intent = switch (event) {
            case ASK_CLARIFICATION -> classification.intent() == Intent.CLARIFICATION
                    ? previous.scenarioIntent() : classification.intent();
            case REFUSE -> classification.intent() == Intent.CONSULTATION ? Intent.CONSULTATION : null;
            default -> previous.scenarioIntent();
        };
        return transition(previous, event, intent, 0);
    }

    /** Применяет внутреннее событие к состоянию, проверяя его исходный статус. */
    public ScenarioTransition apply(ScenarioState previous, ScenarioAction event) {
        if (previous == null || event == null) {
            throw new IllegalArgumentException("Данные перехода сценария обязательны");
        }
        if (event == ScenarioAction.REPEAT_CONFIRMATION || event == ScenarioAction.REFUSE_CONFIRMATION) {
            requireSource(previous, event);
            return new ScenarioTransition(event.action(), previous);
        }
        Intent intent = switch (event) {
            case OFFER_BUG_REPORT, CONFIRM_BUG_REPORT -> Intent.BUG_REPORT;
            case OFFER_ESCALATION, ESCALATE_AFTER_FAILURES, CONFIRM_ESCALATION -> Intent.ESCALATION;
            case ANSWER -> Intent.CONSULTATION;
            case REJECT_REQUEST -> null;
            case REFUSE -> previous.scenarioIntent() == Intent.CONSULTATION ? Intent.CONSULTATION : null;
            default -> previous.scenarioIntent();
        };
        int failures = event == ScenarioAction.FAILED_CLARIFICATION_RETRY
                ? previous.clarificationFailures() + 1 : 0;
        return transition(previous, event, intent, failures);
    }

    /** Фиксирует фактически созданный черновик после текстового согласия. */
    public ScenarioTransition afterDraft(ScenarioState previous, RequestType type) {
        return apply(previous, type == RequestType.BUG_REPORT
                ? ScenarioAction.CONFIRM_BUG_REPORT : ScenarioAction.CONFIRM_ESCALATION);
    }

    /** Сбрасывает предложение после отказа пользователя. */
    public ScenarioTransition afterRejection(ScenarioState previous) {
        return apply(previous, ScenarioAction.REJECT_REQUEST);
    }

    /** Сохраняет ожидание после неоднозначного ответа. */
    public ScenarioTransition afterUnclear(ScenarioState previous) {
        return apply(previous, ScenarioAction.REPEAT_CONFIRMATION);
    }

    /** Сохраняет согласование после отказа генерации черновика. */
    public ScenarioTransition afterGenerationRefusal(ScenarioState previous) {
        return apply(previous, ScenarioAction.REFUSE_CONFIRMATION);
    }

    private ScenarioTransition transition(ScenarioState previous, ScenarioAction event,
                                          Intent scenarioIntent, int clarificationFailures) {
        requireSource(previous, event);
        if (event == ScenarioAction.CONFIRM_BUG_REPORT && previous.scenarioIntent() != Intent.BUG_REPORT
                || event == ScenarioAction.CONFIRM_ESCALATION && previous.scenarioIntent() != Intent.ESCALATION) {
            throw new IllegalStateException("Тип обращения не совпадает с предложенным сценарием");
        }
        int failures = event.targetStatus() == ScenarioStatus.AWAITING_CLARIFICATION ? clarificationFailures : 0;
        if (event == ScenarioAction.FAILED_CLARIFICATION_RETRY && failures >= 3) {
            throw new IllegalStateException("Третье неуспешное уточнение должно предлагать эскалацию");
        }
        if (event == ScenarioAction.OFFER_BUG_REPORT) {
            scenarioIntent = Intent.BUG_REPORT;
        } else if (event == ScenarioAction.OFFER_ESCALATION || event == ScenarioAction.ESCALATE_AFTER_FAILURES) {
            scenarioIntent = Intent.ESCALATION;
        }
        return new ScenarioTransition(event.action(), new ScenarioState(scenarioIntent,
                event.targetStatus() == ScenarioStatus.AWAITING_CLARIFICATION,
                event.targetStatus() == ScenarioStatus.AWAITING_REQUEST_CONFIRMATION, failures));
    }

    private void requireSource(ScenarioState previous, ScenarioAction event) {
        if (!event.sourceStatuses().contains(previous.status())) {
            throw new IllegalStateException("Действие сценария " + event + " недопустимо из состояния " + previous.status());
        }
    }
}
