package ru.erdc.isup.supportbot.ai.model.record;

import java.util.List;
import java.util.Map;

/**
 * Вход генерации ответа с системным prompt, контекстом и допустимыми источниками.
 * @param systemPrompt Системная инструкция модели.
 * @param context Контекст диалога или вызова.
 * @param passedCandidates Фрагменты, переданные генератору.
 */
public record AnswerRequest(
        String systemPrompt,
        DialogAiContext context,
        List<SearchCandidate> passedCandidates) {

    /** Копирует допустимые источники для неизменяемого входа. */
    public AnswerRequest {
        passedCandidates = List.copyOf(passedCandidates);
    }

    /** Данные, сериализуемые в user-сообщение генератора. */
    public Map<String, Object> input() {
        return Map.of("history", context.history(), "state", context.state(),
                "currentText", context.currentText(), "candidates", passedCandidates);
    }
}
