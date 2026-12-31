package ru.erdc.isup.supportbot.message.model.record;

import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.common.enumeration.Action;

/**
 * Действие и новое состояние сценария.
 * @param action Действие модели или приложения.
 * @param state Состояние сценария.
 */
public record ScenarioTransition(Action action, ScenarioState state) {
}
