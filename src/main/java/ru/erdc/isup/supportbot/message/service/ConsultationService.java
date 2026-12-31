package ru.erdc.isup.supportbot.message.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.AnswerRequest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.AnswerSource;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.model.record.SearchCandidate;
import ru.erdc.isup.supportbot.ai.model.record.ValidatedSource;
import ru.erdc.isup.supportbot.ai.prompt.PromptRegistry;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.knowledge.model.record.KnowledgeSearchResult;
import ru.erdc.isup.supportbot.message.model.record.ConsultationOutcome;

/** Формирует и проверяет ответы генератора без выдуманных источников. */
@Service
@RequiredArgsConstructor
public class ConsultationService {
    private static final String PROMPT_LIMIT_TEXT =
            "Контекст диалога слишком длинный. Начните новый диалог и кратко повторите вопрос.";
    private static final String NO_SUPPORT_TEXT =
            "В активной версии инструкции я не нашёл достаточного основания для ответа. "
                    + "Могу помочь сформулировать вопрос специалисту.";
    private static final String OUT_OF_SCOPE_TEXT =
            "Я консультирую по ИСУП и загруженным инструкциям. Для вопроса вне этой темы используйте подходящий канал поддержки.";

    private final AiProvider provider;
    private final PromptRegistry promptRegistry;
    private final SupportBotProperties properties;
    private final ObjectMapper objectMapper;

    /**
     * Формирует ответ без поиска по базе знаний.
     * Собирает direct-prompt с историей диалога и пустым списком кандидатов.
     * До вызова модели проверяет общий лимит длины prompt и при превышении возвращает отказ.
     * Вызывает генератор один раз, затем проверяет действие, текст и отсутствие источников.
     * Возвращает ответ или уточнение модели без документов и цитат.
     */
    public ConsultationOutcome answerWithoutKnowledge(DialogAiContext context, Duration timeout) {
        AnswerRequest request = new AnswerRequest(promptRegistry.bundle().directAnswerPrompt(), context, List.of());
        if (promptChars(request) > properties.getAi().getPromptMaxChars()) {
            return new ConsultationOutcome(Action.REFUSE, PROMPT_LIMIT_TEXT, RefusalReason.PROMPT_LIMIT_EXCEEDED,
                    List.of(), List.of(), provider.descriptor().configuredChatModel());
        }
        AnswerResult result = provider.answer(request, timeout);
        validateDirect(result);
        return new ConsultationOutcome(result.action(), result.answer().trim(), result.refusalReason(),
                List.of(), List.of(), result.chatModel());
    }

    /**
     * Формирует ответ по найденным фрагментам базы знаний.
     * При пустом поиске возвращает предметный отказ без дополнительного вызова модели.
     * Удаляет кандидатов с конца, пока prompt не уложится в лимит, и вызывает генератор один раз.
     * Проверяет действие, текст и согласованность причины отказа.
     * Для ANSWER принимает цитаты только из фактически переданных кандидатов и проверяет их дословно.
     * Некорректные или отсутствующие источники превращает в безопасный SOURCE_VALIDATION_FAILED.
     * Сохраняет снимок документов поиска независимо от выбранного результата.
     */
    public ConsultationOutcome answer(DialogAiContext context, KnowledgeSearchResult search, Duration timeout) {
        if (search.refusalReason() != null || search.candidates().isEmpty()) {
            RefusalReason reason = search.refusalReason() == null ? RefusalReason.LOW_SIMILARITY : search.refusalReason();
            return refusal(reason, search.snapshotDocumentIds(), provider.descriptor().configuredChatModel());
        }
        List<SearchCandidate> passed = new ArrayList<>(search.candidates());
        AnswerRequest request = null;
        while (!passed.isEmpty()) {
            request = new AnswerRequest(promptRegistry.bundle().answerPrompt(), context, passed);
            if (promptChars(request) <= properties.getAi().getPromptMaxChars()) {
                break;
            }
            passed.removeLast();
        }
        if (passed.isEmpty()) {
            return refusal(RefusalReason.PROMPT_LIMIT_EXCEEDED, search.snapshotDocumentIds(),
                    provider.descriptor().configuredChatModel());
        }
        AnswerResult result = provider.answer(request, timeout);
        validateRag(result);
        if (result.action() == Action.ANSWER) {
            List<ValidatedSource> sources = validateSources(result.sources(), passed);
            if (sources == null) {
                return refusal(RefusalReason.SOURCE_VALIDATION_FAILED, search.snapshotDocumentIds(), result.chatModel());
            }
            return new ConsultationOutcome(Action.ANSWER, result.answer().trim(), null, sources,
                    search.snapshotDocumentIds(), result.chatModel());
        }
        if (!result.sources().isEmpty()) {
            return refusal(RefusalReason.SOURCE_VALIDATION_FAILED, search.snapshotDocumentIds(), result.chatModel());
        }
        if (result.action() == Action.REFUSE) {
            return refusal(result.refusalReason(), search.snapshotDocumentIds(), result.chatModel());
        }
        return new ConsultationOutcome(result.action(), result.answer().trim(), null, List.of(),
                search.snapshotDocumentIds(), result.chatModel());
    }

    private List<ValidatedSource> validateSources(List<AnswerSource> sources, List<SearchCandidate> passed) {
        if (sources == null || sources.isEmpty()) {
            return null;
        }
        Map<UUID, SearchCandidate> byId = new HashMap<>();
        for (SearchCandidate candidate : passed) {
            byId.put(candidate.chunkId(), candidate);
        }
        Set<UUID> used = new HashSet<>();
        List<ValidatedSource> validated = new ArrayList<>();
        for (AnswerSource source : sources) {
            if (source == null || source.chunkId() == null || source.quote() == null
                    || source.quote().isEmpty() || source.quote().length() > 1000
                    || !used.add(source.chunkId())) {
                return null;
            }
            SearchCandidate candidate = byId.get(source.chunkId());
            if (candidate == null || !candidate.content().contains(source.quote())) {
                return null;
            }
            validated.add(new ValidatedSource(candidate, source.quote()));
        }
        return List.copyOf(validated);
    }

    private void validateRag(AnswerResult result) {
        validateAnswer(result);
        if (result.sources() == null) {
            throw ProviderException.invalidResponse("В RAG-ответе отсутствует список источников");
        }
    }

    private void validateDirect(AnswerResult result) {
        validateAnswer(result);
        if (result.sources() == null) {
            throw ProviderException.invalidResponse("В ответе без базы знаний отсутствует список источников");
        }
        if (!result.sources().isEmpty()) {
            throw ProviderException.invalidResponse("Ответ без базы знаний не должен содержать источники");
        }
    }

    private void validateAnswer(AnswerResult result) {
        if (result == null || result.action() == null) {
            throw ProviderException.invalidResponse("В ответе генератора отсутствует действие");
        }
        if (result.answer() == null || result.answer().isBlank() || result.answer().length() > 4000) {
            throw ProviderException.invalidResponse("Текст ответа генератора пуст или превышает 4000 символов");
        }
        if (result.action() != Action.ANSWER && result.action() != Action.ASK_CLARIFICATION
                && result.action() != Action.REFUSE) {
            throw ProviderException.invalidResponse("Действие генератора недопустимо для консультации");
        }
        if ((result.action() == Action.ANSWER || result.action() == Action.ASK_CLARIFICATION)
                && result.refusalReason() != null) {
            throw ProviderException.invalidResponse("Причина отказа указана для успешного ответа или уточнения");
        }
        if (result.action() == Action.REFUSE && result.refusalReason() == null) {
            throw ProviderException.invalidResponse("Для отказа генератора не указана причина");
        }
    }

    private ConsultationOutcome refusal(RefusalReason reason, List<UUID> snapshot, String chatModel) {
        String text = switch (reason) {
            case PROMPT_LIMIT_EXCEEDED -> PROMPT_LIMIT_TEXT;
            case OUT_OF_SCOPE -> OUT_OF_SCOPE_TEXT;
            default -> NO_SUPPORT_TEXT;
        };
        return new ConsultationOutcome(Action.REFUSE, text, reason, List.of(), snapshot, chatModel);
    }

    private int promptChars(AnswerRequest request) {
        try {
            return request.systemPrompt().length() + objectMapper.writeValueAsString(request.input()).length();
        } catch (JsonProcessingException exception) {
            throw ProviderException.invalidResponse("Не удалось сериализовать вход генератора");
        }
    }
}
