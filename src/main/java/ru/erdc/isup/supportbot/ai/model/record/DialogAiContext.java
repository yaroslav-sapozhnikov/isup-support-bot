package ru.erdc.isup.supportbot.ai.model.record;

import java.util.List;

/**
 * Самодостаточный AI-контекст выбранного диалога.
 * @param history Завершённые пары сообщений.
 * @param state Состояние сценария.
 * @param currentText Текст новой реплики.
 */
public record DialogAiContext(List<DialogHistoryPair> history, ScenarioState state, String currentText) {
    /** Защищает историю диалога от последующих изменений. */
    public DialogAiContext {
        history = List.copyOf(history);
    }
}
