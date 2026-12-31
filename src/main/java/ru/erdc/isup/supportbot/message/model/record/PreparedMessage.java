package ru.erdc.isup.supportbot.message.model.record;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ru.erdc.isup.supportbot.ai.model.record.DialogHistoryPair;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;

/** Снимок входного сообщения, сценария и истории, подготовленный до вызова Cloud. */
public record PreparedMessage(
        UUID dialogId,
        String text,
        Instant receivedAt,
        Instant startedAt,
        ScenarioState previousState,
        List<DialogHistoryPair> history) {
    public PreparedMessage {
        history = List.copyOf(history);
    }
}
