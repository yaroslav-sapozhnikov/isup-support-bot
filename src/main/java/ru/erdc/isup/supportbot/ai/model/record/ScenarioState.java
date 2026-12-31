package ru.erdc.isup.supportbot.ai.model.record;

import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ScenarioStatus;

/**
 * Сохранённое состояние многошагового сценария диалога.
 * @param scenarioIntent Намерение сценария.
 * @param awaitingClarification Признак ожидания уточнения.
 * @param awaitingRequestConfirmation Признак ожидания согласия на обращение.
 * @param clarificationFailures Число неуспешных уточнений.
 */
public record ScenarioState(Intent scenarioIntent, boolean awaitingClarification,
                            boolean awaitingRequestConfirmation, int clarificationFailures) {
    /** Проверяет несовместимые ожидания и диапазон счётчика. */
    public ScenarioState {
        if (scenarioIntent == Intent.CLARIFICATION || clarificationFailures < 0 || clarificationFailures > 3
                || awaitingClarification && awaitingRequestConfirmation) {
            throw new IllegalArgumentException("Некорректное состояние сценария");
        }
    }

    /** Возвращает статус, вычисленный из сохранённых признаков ожидания. */
    public ScenarioStatus status() {
        if (awaitingRequestConfirmation) {
            return ScenarioStatus.AWAITING_REQUEST_CONFIRMATION;
        }
        return awaitingClarification ? ScenarioStatus.AWAITING_CLARIFICATION : ScenarioStatus.IDLE;
    }

    /** Создаёт состояние без ожидания согласия на обращение. */
    public ScenarioState(Intent scenarioIntent, boolean awaitingClarification, int clarificationFailures) {
        this(scenarioIntent, awaitingClarification, false, clarificationFailures);
    }
}
