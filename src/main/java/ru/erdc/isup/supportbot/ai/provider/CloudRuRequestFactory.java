package ru.erdc.isup.supportbot.ai.provider;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuChatRequest;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuEmbeddingRequest;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuJsonSchema;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuMessage;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuResponseFormat;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuTokenizeRequest;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.AnswerRequest;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationRequest;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.model.record.DraftRequest;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;

import static ru.erdc.isup.supportbot.ai.constant.CloudRuResponseSchemas.ANSWER_SCHEMA;
import static ru.erdc.isup.supportbot.ai.constant.CloudRuResponseSchemas.CLASSIFICATION_SCHEMA;
import static ru.erdc.isup.supportbot.ai.constant.CloudRuResponseSchemas.DRAFT_SCHEMA;

/** Формирует типизированные запросы Cloud из доменных операций. */
@Component
@RequiredArgsConstructor
public class CloudRuRequestFactory {
    private final SupportBotProperties properties;
    private final ObjectMapper objectMapper;

    /** Создаёт запрос классификации намерения. */
    public CloudRuChatRequest classification(ClassificationRequest request) {
        return chat(request.systemPrompt(), context(request.context()), CLASSIFICATION_SCHEMA);
    }

    /** Создаёт запрос консультационного ответа. */
    public CloudRuChatRequest answer(AnswerRequest request) {
        return chat(request.systemPrompt(), request.input(), ANSWER_SCHEMA);
    }

    /** Создаёт запрос однократной генерации черновика. */
    public CloudRuChatRequest draft(DraftRequest request) {
        return chat(request.systemPrompt(), Map.of("context", request.context(), "type", request.type()), DRAFT_SCHEMA);
    }

    /** Создаёт запрос embeddings без изменения входных текстов. */
    public CloudRuEmbeddingRequest embeddings(List<String> texts) {
        return new CloudRuEmbeddingRequest(properties.getCloudRu().getEmbeddingModel(), texts);
    }

    /** Создаёт запрос подсчёта токенов без изменения текста. */
    public CloudRuTokenizeRequest tokenize(String text) {
        return new CloudRuTokenizeRequest(properties.getCloudRu().getEmbeddingModel(), text);
    }

    private CloudRuChatRequest chat(String systemPrompt, Object input, String schema) {
        try {
            String user = objectMapper.writeValueAsString(input);
            Map<String, Object> schemaMap = objectMapper.readValue(schema, new TypeReference<>() { });
            CloudRuResponseFormat format = new CloudRuResponseFormat("json_schema",
                    new CloudRuJsonSchema("response", schemaMap, true));
            return new CloudRuChatRequest(properties.getCloudRu().getChatModel(), 0.2,
                    List.of(new CloudRuMessage("system", systemPrompt), new CloudRuMessage("user", user)), format);
        } catch (IOException | IllegalArgumentException exception) {
            throw ProviderException.invalidResponse("Не удалось подготовить запрос к модели");
        }
    }

    private Map<String, Object> context(DialogAiContext context) {
        return Map.of("history", context.history(), "state", context.state(), "currentText", context.currentText());
    }
}
