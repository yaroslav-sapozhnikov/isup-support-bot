package ru.erdc.isup.supportbot.ai.provider;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuChatResponse;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuEmbeddingData;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuEmbeddingResponse;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuTokenizeResponse;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.dto.CloudRuAnswerContent;
import ru.erdc.isup.supportbot.ai.model.dto.CloudRuAnswerSource;
import ru.erdc.isup.supportbot.ai.model.dto.CloudRuClassificationContent;
import ru.erdc.isup.supportbot.ai.model.dto.CloudRuDraftContent;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.AnswerSource;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.RequestData;

/** Преобразует транспортные ответы Cloud в проверенные доменные результаты. */
@Component
@RequiredArgsConstructor
public class CloudRuResponseMapper {
    private static final Set<String> CLASSIFICATION_FIELDS = Set.of("intent", "confidence", "action", "searchQuery",
            "clarificationQuestion", "clarificationResult", "requestConfirmation", "refusalReason");
    private static final Set<String> ANSWER_FIELDS = Set.of("action", "answer", "sources", "refusalReason");
    private static final Set<String> DRAFT_FIELDS = Set.of("title", "description");

    private final ObjectMapper objectMapper;

    /** Разбирает классификацию намерения. */
    public ClassificationResult classification(CloudRuChatResponse response, String configuredModel) {
        CloudRuClassificationContent content = content(response, CloudRuClassificationContent.class,
                CLASSIFICATION_FIELDS, false);
        if (content.intent() == null || content.confidence() == null || content.action() == null
                || content.clarificationResult() == null || content.requestConfirmation() == null
                || !Double.isFinite(content.confidence().doubleValue())) {
            throw ProviderException.invalidResponse("Классификация содержит незаполненные обязательные поля");
        }
        return new ClassificationResult(content.intent(), content.confidence(), content.action(), content.searchQuery(),
                content.clarificationQuestion(), content.clarificationResult(), content.requestConfirmation(),
                content.refusalReason(), responseModel(response, configuredModel));
    }

    /** Разбирает ответ и проверяет источники. */
    public AnswerResult answer(CloudRuChatResponse response, String configuredModel) {
        CloudRuAnswerContent content = content(response, CloudRuAnswerContent.class, ANSWER_FIELDS, false);
        if (content.action() == null || content.answer() == null || content.sources() == null) {
            throw ProviderException.invalidResponse("Ответ содержит незаполненные обязательные поля");
        }
        List<AnswerSource> sources = new ArrayList<>();
        for (CloudRuAnswerSource source : content.sources()) {
            if (source == null || source.chunkId() == null || source.quote() == null) {
                throw ProviderException.invalidResponse("Источник ответа содержит незаполненные поля");
            }
            sources.add(new AnswerSource(source.chunkId(), source.quote()));
        }
        return new AnswerResult(content.action(), content.answer(), sources, content.refusalReason(),
                responseModel(response, configuredModel));
    }

    /** Разбирает черновик и отклоняет неизвестные поля. */
    public DraftResult draft(CloudRuChatResponse response, String configuredModel) {
        CloudRuDraftContent content = content(response, CloudRuDraftContent.class, DRAFT_FIELDS, true);
        if (content.title() == null || content.description() == null) {
            throw ProviderException.invalidResponse("Черновик содержит незаполненные обязательные поля");
        }
        return new DraftResult(new RequestData(content.title(), content.description()),
                responseModel(response, configuredModel));
    }

    /** Проверяет модель, порядок и размерность embeddings. */
    public List<float[]> embeddings(CloudRuEmbeddingResponse response, int expectedCount,
                                    String expectedModel, int expectedDimensions) {
        if (response == null || !expectedModel.equals(response.model())
                || response.data() == null || response.data().size() != expectedCount) {
            throw ProviderException.invalidResponse("Ответ с векторами имеет неожиданную модель или размер пакета");
        }
        List<float[]> ordered = new ArrayList<>(expectedCount);
        for (int index = 0; index < expectedCount; index++) {
            ordered.add(null);
        }
        for (CloudRuEmbeddingData item : response.data()) {
            if (item == null || item.index() < 0 || item.index() >= expectedCount
                    || ordered.get(item.index()) != null) {
                throw ProviderException.invalidResponse("Ответ с векторами содержит неверный индекс");
            }
            float[] vector = item.embedding();
            if (vector == null || vector.length != expectedDimensions) {
                throw ProviderException.invalidResponse("Вектор имеет неверную размерность");
            }
            double norm = 0;
            for (float coordinate : vector) {
                if (!Float.isFinite(coordinate)) {
                    throw ProviderException.invalidResponse("Вектор содержит нефинитную координату");
                }
                norm += coordinate * coordinate;
            }
            if (!Double.isFinite(norm) || norm <= 0) {
                throw ProviderException.invalidResponse("Вектор имеет нулевую норму");
            }
            ordered.set(item.index(), vector);
        }
        return ordered;
    }

    /** Проверяет целое неотрицательное количество токенов. */
    public int tokenCount(CloudRuTokenizeResponse response) {
        if (response == null || response.count() == null || response.count().signum() < 0) {
            throw ProviderException.invalidResponse("Ответ подсчёта токенов содержит неверное количество токенов");
        }
        try {
            return response.count().intValueExact();
        } catch (ArithmeticException exception) {
            throw ProviderException.invalidResponse("Ответ подсчёта токенов содержит неверное количество токенов");
        }
    }

    private <T> T content(CloudRuChatResponse response, Class<T> type, Set<String> requiredFields,
                          boolean rejectUnknown) {
        try {
            if (response == null || response.choices() == null || response.choices().isEmpty()
                    || response.choices().getFirst() == null || response.choices().getFirst().message() == null
                    || response.choices().getFirst().message().content() == null) {
                throw ProviderException.invalidResponse("В ответе отсутствует структурированное содержимое");
            }
            JsonNode tree = objectMapper.reader()
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(response.choices().getFirst().message().content());
            if (tree == null || !tree.isObject()) {
                throw ProviderException.invalidResponse("Структурированное содержимое должно быть JSON-объектом");
            }
            for (String field : requiredFields) {
                if (!tree.has(field)) {
                    throw ProviderException.invalidResponse("В ответе отсутствует обязательное поле: " + field);
                }
            }
            validateScalarTypes(tree, type);
            if (type == CloudRuAnswerContent.class && tree.path("sources").isArray()) {
                for (JsonNode source : tree.path("sources")) {
                    validateScalarTypes(source, CloudRuAnswerSource.class);
                }
            }
            var reader = objectMapper.readerFor(type);
            if (rejectUnknown) {
                reader = reader.with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
            }
            return reader.readValue(tree);
        } catch (IOException | IllegalArgumentException exception) {
            throw ProviderException.invalidResponse("Структурированное содержимое содержит некорректный JSON");
        }
    }

    private void validateScalarTypes(JsonNode tree, Class<?> type) {
        if (tree == null || !tree.isObject() || !type.isRecord()) {
            throw ProviderException.invalidResponse("Содержимое ответа должно быть JSON-объектом");
        }
        for (var component : type.getRecordComponents()) {
            JsonNode value = tree.get(component.getName());
            if (value == null || value.isNull()) {
                continue;
            }
            Class<?> fieldType = component.getType();
            boolean valid = true;
            if (fieldType == String.class || fieldType == UUID.class || Enum.class.isAssignableFrom(fieldType)) {
                valid = value.isTextual();
            } else if (fieldType == BigDecimal.class) {
                valid = value.isNumber();
            } else if (List.class.isAssignableFrom(fieldType)) {
                valid = value.isArray();
            }
            if (!valid) {
                throw ProviderException.invalidResponse("Поле ответа имеет неверный тип: " + component.getName());
            }
        }
    }

    private String responseModel(CloudRuChatResponse response, String configuredModel) {
        String model = response.model();
        return model == null || model.isBlank() ? configuredModel : model;
    }
}
