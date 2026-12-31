package ru.erdc.isup.supportbot.message.enumeration;

import java.util.Set;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ScenarioStatus;

import static ru.erdc.isup.supportbot.common.enumeration.ScenarioStatus.AWAITING_CLARIFICATION;
import static ru.erdc.isup.supportbot.common.enumeration.ScenarioStatus.AWAITING_REQUEST_CONFIRMATION;
import static ru.erdc.isup.supportbot.common.enumeration.ScenarioStatus.IDLE;

/** Допустимый переход сценария с явными исходными и целевым статусами. */
public enum ScenarioAction {
    ASK_CLARIFICATION(Set.of(IDLE, AWAITING_CLARIFICATION), AWAITING_CLARIFICATION, Action.ASK_CLARIFICATION),
    FAILED_CLARIFICATION_RETRY(Set.of(AWAITING_CLARIFICATION), AWAITING_CLARIFICATION, Action.ASK_CLARIFICATION),
    ESCALATE_AFTER_FAILURES(Set.of(AWAITING_CLARIFICATION), AWAITING_REQUEST_CONFIRMATION, Action.OFFER_ESCALATION),
    OFFER_BUG_REPORT(Set.of(IDLE, AWAITING_CLARIFICATION), AWAITING_REQUEST_CONFIRMATION, Action.OFFER_BUG_REPORT),
    OFFER_ESCALATION(Set.of(IDLE, AWAITING_CLARIFICATION), AWAITING_REQUEST_CONFIRMATION, Action.OFFER_ESCALATION),
    ANSWER(Set.of(IDLE, AWAITING_CLARIFICATION), IDLE, Action.ANSWER),
    REFUSE(Set.of(IDLE, AWAITING_CLARIFICATION), IDLE, Action.REFUSE),
    CONFIRM_BUG_REPORT(Set.of(AWAITING_REQUEST_CONFIRMATION), IDLE, Action.DRAFT_BUG_REPORT),
    CONFIRM_ESCALATION(Set.of(AWAITING_REQUEST_CONFIRMATION), IDLE, Action.DRAFT_ESCALATION),
    REJECT_REQUEST(Set.of(AWAITING_REQUEST_CONFIRMATION), IDLE, Action.ANSWER),
    REPEAT_CONFIRMATION(Set.of(AWAITING_REQUEST_CONFIRMATION), AWAITING_REQUEST_CONFIRMATION,
            Action.ASK_CLARIFICATION),
    REFUSE_CONFIRMATION(Set.of(AWAITING_REQUEST_CONFIRMATION), AWAITING_REQUEST_CONFIRMATION, Action.REFUSE);

    private final Set<ScenarioStatus> sourceStatuses;
    private final ScenarioStatus targetStatus;
    private final Action action;

    ScenarioAction(Set<ScenarioStatus> sourceStatuses, ScenarioStatus targetStatus, Action action) {
        this.sourceStatuses = sourceStatuses;
        this.targetStatus = targetStatus;
        this.action = action;
    }

    /** Исходные статусы, из которых разрешён переход. */
    public Set<ScenarioStatus> sourceStatuses() {
        return sourceStatuses;
    }

    /** Статус после успешного перехода. */
    public ScenarioStatus targetStatus() {
        return targetStatus;
    }

    /** Действие, сохраняемое в BOT-сообщении. */
    public Action action() {
        return action;
    }
}
