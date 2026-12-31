package ru.erdc.isup.supportbot.request.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.model.record.DraftRequest;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.ai.prompt.PromptRegistry;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.common.util.StringUtils;
import ru.erdc.isup.supportbot.request.model.record.DraftGeneration;

/** Выполняет однократную генерацию обращения после согласия пользователя. */
@Service
@RequiredArgsConstructor
public class DraftService {
    private static final String PROMPT_LIMIT_TEXT =
            "Контекст диалога слишком длинный. Начните новый диалог и кратко повторите вопрос.";

    private final AiProvider provider;
    private final PromptRegistry promptRegistry;
    private final SupportBotProperties properties;
    private final ObjectMapper objectMapper;

    /** Вызывает генератор не более одного раза и возвращает проверенное содержимое обращения. */
    public DraftGeneration generate(DialogAiContext context, RequestType type, Duration timeout) {
        if (type == null) {
            throw ProviderException.invalidResponse();
        }
        String prompt = type == RequestType.BUG_REPORT
                ? promptRegistry.bundle().bugReportDraftPrompt() : promptRegistry.bundle().escalationDraftPrompt();
        DraftRequest request = new DraftRequest(prompt, context, type);
        if (promptChars(request) > properties.getAi().getPromptMaxChars()) {
            return new DraftGeneration(type, Action.REFUSE, PROMPT_LIMIT_TEXT, null,
                    provider.descriptor().configuredChatModel(), RefusalReason.PROMPT_LIMIT_EXCEEDED);
        }
        DraftResult result = provider.draft(request, timeout);
        if (result == null || result.data() == null) {
            throw ProviderException.invalidResponse();
        }
        RequestData data = new RequestData(StringUtils.trimToNull(result.data().title()),
                StringUtils.trimToNull(result.data().description()));
        validate(data.title(), 200);
        validate(data.description(), 20000);
        Action action = type == RequestType.BUG_REPORT ? Action.DRAFT_BUG_REPORT : Action.DRAFT_ESCALATION;
        return new DraftGeneration(type, action, draftText(type), data, result.chatModel(), null);
    }

    /**
     * Подсчитывает символы системного prompt и сериализованного контекста.
     * @param request Запрос генерации.
     * @return Размер фактического входа модели в символах.
     */
    private int promptChars(DraftRequest request) {
        try {
            Map<String, Object> input = new HashMap<>();
            input.put("context", request.context());
            input.put("type", request.type());
            return request.systemPrompt().length() + objectMapper.writeValueAsString(input).length();
        } catch (JsonProcessingException | RuntimeException exception) {
            throw ProviderException.invalidResponse();
        }
    }

    /**
     * Отклоняет пустое или превышающее ограничение поле ответа модели.
     * @param value Нормализованное значение поля.
     * @param limit Максимально допустимая длина.
     */
    private void validate(String value, int limit) {
        if (StringUtils.isBlank(value) || value.length() > limit) {
            throw ProviderException.invalidResponse();
        }
    }

    /**
     * Возвращает пояснение к созданному черновику соответствующего типа.
     * @param type Тип обращения.
     * @return Текст BOT-сообщения.
     */
    private String draftText(RequestType type) {
        return type == RequestType.BUG_REPORT
                ? "Черновик баг-репорта создан. Проверьте и при необходимости исправьте его перед отправкой."
                : "Черновик обращения создан. Проверьте и при необходимости исправьте его перед отправкой.";
    }
}
