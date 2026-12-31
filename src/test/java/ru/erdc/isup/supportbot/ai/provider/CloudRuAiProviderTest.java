package ru.erdc.isup.supportbot.ai.provider;



import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import ru.erdc.isup.supportbot.ai.client.CloudRuFeignClient;
import ru.erdc.isup.supportbot.ai.config.CloudRuFeignConfig;
import ru.erdc.isup.supportbot.ai.model.record.AnswerRequest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerSource;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationRequest;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.model.record.DraftRequest;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(OutputCaptureExtension.class)
@DisplayName("OpenAI-совместимый адаптер Cloud.ru")
class CloudRuAiProviderTest {

    private static final String API_KEY = "test-cloud-secret";
    private static final String CHAT_MODEL = "Cloud-Chat-Test";
    private static final String EMBEDDING_MODEL = "ai-sage/Giga-Embeddings-instruct-480M";
    private static final String INSTRUCT_QUERY = "Instruct: Найди фрагмент инструкции ИСУП, который содержит ответ на вопрос\n"
            + "Query: срок отчёта";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Queue<StubResponse> responses = new ConcurrentLinkedQueue<>();
    private final List<CapturedRequest> requests = new ArrayList<>();
    private HttpServer server;
    private SupportBotProperties properties;
    private CloudRuAiProvider provider;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] requestBody = exchange.getRequestBody().readAllBytes();
            synchronized (requests) {
                requests.add(new CapturedRequest(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                        exchange.getRequestHeaders().getFirst("Authorization"),
                        new String(requestBody, StandardCharsets.UTF_8)));
            }
            StubResponse response = responses.poll();
            if (response == null) {
                response = new StubResponse(500, "{}", Duration.ZERO);
            }
            if (!response.delay().isZero()) {
                try {
                    Thread.sleep(response.delay().toMillis());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] body = response.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(response.status(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        properties = new SupportBotProperties();
        properties.getAi().setConnectTimeout(Duration.ofMillis(100));
        properties.getAi().setReadTimeout(Duration.ofMillis(500));
        properties.getAi().setEmbeddingReadTimeout(Duration.ofMillis(500));
        provider = newProvider();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("Descriptor обозначает CLOUD_RU, а legacy TEST-ответ отключён")
    void descriptorIdentifiesCloudProvider() {
        assertEquals(EmbeddingProvider.CLOUD_RU, provider.descriptor().embeddingProvider());
        assertEquals(EMBEDDING_MODEL, provider.descriptor().embeddingModel());
        assertEquals(1024, provider.descriptor().embeddingDimensions());
        assertEquals(CHAT_MODEL, provider.descriptor().configuredChatModel());
        assertEquals(0, requests.size());
    }

    @Test
    @DisplayName("Classification использует Cloud API key, chat model и JSON Schema")
    void classificationUsesCloudConfigurationAndActualModel() throws Exception {
        String content = MAPPER.writeValueAsString(mapOfNullable(
                "intent", "CONSULTATION", "confidence", 0.91, "action", "ANSWER",
                "searchQuery", "срок отчёта", "clarificationQuestion", null,
                "clarificationResult", "NOT_APPLICABLE", "requestConfirmation", "NOT_APPLICABLE",
                "refusalReason", null, "unknownField", "ignored"));
        respond(chatResponse(content, "cloud-chat-actual-version"));

        ClassificationResult result = provider.classify(new ClassificationRequest("system", context("вопрос")),
                Duration.ofMillis(300));

        assertEquals(Intent.CONSULTATION, result.intent());
        assertEquals(new BigDecimal("0.91"), result.confidence());
        assertEquals("cloud-chat-actual-version", result.chatModel());
        CapturedRequest request = requests.getFirst();
        assertEquals("/v1/chat/completions", request.path());
        assertEquals("Bearer " + API_KEY, request.authorization());
        JsonNode body = MAPPER.readTree(request.body());
        assertEquals(CHAT_MODEL, body.at("/model").asText());
        assertEquals(0.2, body.at("/temperature").asDouble());
        assertEquals("json_schema", body.at("/response_format/type").asText());
        assertTrue(body.at("/response_format/json_schema/schema").isObject());
        assertTrue(body.at("/response_format/json_schema/strict").asBoolean());
        assertFalse(body.has("tools"));
        assertFalse(body.has("stream"));
    }

    @Test
    @DisplayName("Answer разбирает источники и использует configured Cloud model как fallback")
    void answerParsesSourcesAndUsesConfiguredModelFallback() throws Exception {
        UUID chunkId = UUID.randomUUID();
        String content = MAPPER.writeValueAsString(mapOfNullable(
                "action", "ANSWER", "answer", "Ответ",
                "sources", List.of(Map.of("chunkId", chunkId.toString(), "quote", "Цитата")),
                "refusalReason", null));
        respond(chatResponse(content, ""));

        var result = provider.answer(new AnswerRequest("system", context("вопрос"), List.of()),
                Duration.ofMillis(300));

        assertEquals(Action.ANSWER, result.action());
        assertEquals(List.of(new AnswerSource(chunkId, "Цитата")), result.sources());
        assertEquals(CHAT_MODEL, result.chatModel());
        assertEquals(1, requests.size());
        JsonNode body = MAPPER.readTree(requests.getFirst().body());
        assertTrue(body.at("/messages/1/content").asText().contains("\"candidates\":[]"));
    }

    @Test
    @DisplayName("Embeddings сохраняет raw document и instruct query без изменений и восстанавливает batch order")
    void embeddingsPreserveExactInputsAndRestoreBatchOrder() throws Exception {
        String rawDocument = "Раздел отчёта\n\nИсходный текст документа";
        float[] first = vector(0.25f);
        float[] second = vector(0.75f);
        respond(embeddingResponse(List.of(
                new IndexedVector(1, second), new IndexedVector(0, first)), EMBEDDING_MODEL));

        List<float[]> result = provider.embed(List.of(rawDocument, INSTRUCT_QUERY), Duration.ofMillis(300));

        assertEquals(0.25f, result.get(0)[0]);
        assertEquals(0.75f, result.get(1)[0]);
        CapturedRequest request = requests.getFirst();
        assertEquals("/v1/embeddings", request.path());
        assertEquals("Bearer " + API_KEY, request.authorization());
        JsonNode body = MAPPER.readTree(request.body());
        assertEquals(EMBEDDING_MODEL, body.at("/model").asText());
        assertEquals(rawDocument, body.at("/input/0").asText());
        assertEquals(INSTRUCT_QUERY, body.at("/input/1").asText());
        assertFalse(body.has("dimensions"));
    }

    @Test
    @DisplayName("Чужое или отсутствующее имя embedding-модели отклоняется даже при 1024 координатах")
    void unexpectedOrMissingEmbeddingModelIsRejected() {
        respond(embeddingResponse(List.of(new IndexedVector(0, vector(0.2f))), "different-model"));
        respond(embeddingResponse(List.of(new IndexedVector(0, vector(0.3f))), null));

        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.embed(List.of("текст"), Duration.ofMillis(300)));
        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.embed(List.of("текст"), Duration.ofMillis(300)));
        assertEquals(2, requests.size());
    }

    @Test
    @DisplayName("Malformed JSON, unknown intent, неверный тип и trailing tokens дают PROVIDER_INVALID_RESPONSE")
    void malformedClassificationIsRejected() throws Exception {
        String valid = validClassification();
        String unknownIntent = MAPPER.writeValueAsString(Map.of(
                "intent", "UNKNOWN", "confidence", 0.9, "action", "ANSWER",
                "searchQuery", "запрос", "clarificationResult", "NOT_APPLICABLE"));
        String stringConfidence = MAPPER.writeValueAsString(Map.of(
                "intent", "CONSULTATION", "confidence", "0.9", "action", "ANSWER",
                "searchQuery", "запрос", "clarificationResult", "NOT_APPLICABLE"));
        respond(json("not-json"));
        respond(chatResponse(unknownIntent, CHAT_MODEL));
        respond(chatResponse(stringConfidence, CHAT_MODEL));
        respond(chatResponse(valid + " {}", CHAT_MODEL));
        respond(chatResponse(valid + " пояснение", CHAT_MODEL));
        respond(chatResponse(" \n" + valid + " \n\t", CHAT_MODEL));

        for (int attempt = 0; attempt < 5; attempt++) {
            assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                    () -> provider.classify(new ClassificationRequest("system", context("вопрос")),
                            Duration.ofMillis(300)));
        }
        ClassificationResult accepted = provider.classify(new ClassificationRequest("system", context("вопрос")),
                Duration.ofMillis(300));
        assertEquals(Action.ANSWER, accepted.action());
        assertEquals(6, requests.size());
    }

    @Test
    @DisplayName("Неверная размерность, нулевой и нефинитный вектор отклоняются")
    void invalidEmbeddingsAreRejected() {
        float[] wrongDimensions = new float[2];
        wrongDimensions[0] = 1;
        respond(embeddingResponse(List.of(new IndexedVector(0, wrongDimensions)), EMBEDDING_MODEL));
        respond(embeddingResponse(List.of(new IndexedVector(0, new float[1024])), EMBEDDING_MODEL));
        String nonfinite = "{\"object\":\"list\",\"data\":[{\"object\":\"embedding\",\"index\":0,"
                + "\"embedding\":[NaN" + ",1".repeat(1023) + "]}],\"model\":\"" + EMBEDDING_MODEL + "\"}";
        respond(json(nonfinite));

        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.embed(List.of("текст"), Duration.ofMillis(300)));
        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.embed(List.of("текст"), Duration.ofMillis(300)));
        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.embed(List.of("текст"), Duration.ofMillis(300)));
    }

    @Test
    @DisplayName("Неполный batch и повторный index отклоняются")
    void invalidEmbeddingBatchIsRejected() {
        respond(embeddingResponse(List.of(), EMBEDDING_MODEL));
        respond(embeddingResponse(List.of(new IndexedVector(0, vector(0.2f)),
                new IndexedVector(0, vector(0.3f))), EMBEDDING_MODEL));

        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.embed(List.of("текст"), Duration.ofMillis(300)));
        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.embed(List.of("первый", "второй"), Duration.ofMillis(300)));
    }

    @Test
    @DisplayName("Token count использует подтверждённый /tokenize и точные raw/instruct входы")
    void tokenCountUsesConfirmedRouteAndExactInputs() throws Exception {
        respond(json("{\"count\":12,\"max_model_len\":8192,\"tokens\":[],\"token_strs\":[]}"));
        respond(json("{\"count\":31,\"max_model_len\":8192,\"tokens\":[],\"token_strs\":[]}"));
        String rawDocument = "Исходный embedding_text";

        int documentCount = provider.countTokens(rawDocument, Duration.ofSeconds(2));
        int queryCount = provider.countTokens(INSTRUCT_QUERY, Duration.ofSeconds(2));

        assertEquals(12, documentCount);
        assertEquals(31, queryCount);
        assertEquals(2, requests.size());
        assertEquals("/tokenize", requests.get(0).path());
        assertEquals("/tokenize", requests.get(1).path());
        JsonNode documentBody = MAPPER.readTree(requests.get(0).body());
        JsonNode queryBody = MAPPER.readTree(requests.get(1).body());
        assertEquals(EMBEDDING_MODEL, documentBody.at("/model").asText());
        assertEquals(rawDocument, documentBody.at("/prompt").asText());
        assertEquals(EMBEDDING_MODEL, queryBody.at("/model").asText());
        assertEquals(INSTRUCT_QUERY, queryBody.at("/prompt").asText());
    }

    @Test
    @DisplayName("Token count отклоняет malformed JSON и невалидное число")
    void invalidTokenCountIsRejected() {
        respond(json("not-json"));
        respond(json("{\"count\":-1}"));
        respond(json("{\"count\":1.5}"));

        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.countTokens("текст", Duration.ofSeconds(2)));
        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.countTokens("текст", Duration.ofSeconds(2)));
        assertProviderError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE,
                () -> provider.countTokens("текст", Duration.ofSeconds(2)));
    }

    @Test
    @DisplayName("HTTP-ошибка token count даёт один вызов и PROVIDER_UNAVAILABLE")
    void tokenCountHttpErrorIsUnavailableWithoutRetry() {
        respond(new StubResponse(500, "{\"error\":{\"message\":\"hidden\"}}", Duration.ZERO));

        assertProviderError(ProviderErrorCode.PROVIDER_UNAVAILABLE,
                () -> provider.countTokens("текст", Duration.ofSeconds(2)));
        assertEquals(1, requests.size());
    }

    @Test
    @DisplayName("Cloud draft баг-репорта использует единые title и Markdown description")
    void bugDraftUsesUnifiedSchemaAndData() throws Exception {
        String content = MAPPER.writeValueAsString(Map.of(
                "title", "Ошибка отчёта", "description", "## Шаги\nОткрыть отчёт"));
        respond(chatResponse(content, "cloud-chat-draft-version"));

        DraftResult result = provider.draft(new DraftRequest("bug prompt", context("Ошибка"),
                RequestType.BUG_REPORT), Duration.ofMillis(300));

        assertEquals(new RequestData("Ошибка отчёта", "## Шаги\nОткрыть отчёт"), result.data());
        assertEquals("cloud-chat-draft-version", result.chatModel());
        CapturedRequest captured = requests.getFirst();
        assertEquals("Bearer " + API_KEY, captured.authorization());
        JsonNode body = MAPPER.readTree(captured.body());
        assertEquals(CHAT_MODEL, body.at("/model").asText());
        assertEquals(0.2, body.at("/temperature").asDouble());
        assertTrue(body.at("/response_format/json_schema/schema/properties/title").isObject());
        assertTrue(body.at("/response_format/json_schema/schema/properties/description").isObject());
        assertFalse(body.at("/response_format/json_schema/schema/additionalProperties").asBoolean(true));
        assertTrue(body.at("/messages/1/content").asText().contains("\"type\":\"BUG_REPORT\""));
    }

    @Test
    @DisplayName("Cloud draft эскалации использует ту же схему и configured model fallback")
    void escalationDraftUsesUnifiedSchemaAndData() throws Exception {
        String content = MAPPER.writeValueAsString(Map.of(
                "title", "Нужен доступ", "description", "## Причина\nНедостаточно прав"));
        respond(chatResponse(content, ""));

        DraftResult result = provider.draft(new DraftRequest("escalation prompt", context("Нужен доступ"),
                RequestType.ESCALATION), Duration.ofMillis(300));

        assertEquals(new RequestData("Нужен доступ", "## Причина\nНедостаточно прав"), result.data());
        assertEquals(CHAT_MODEL, result.chatModel());
        JsonNode body = MAPPER.readTree(requests.getFirst().body());
        assertTrue(body.at("/response_format/json_schema/schema/properties/description").isObject());
    }

    @Test
    @DisplayName("Cloud draft отклоняет trailing tokens, неверные типы и неизвестные поля")
    void malformedDraftIsRejected() throws Exception {
        String valid = MAPPER.writeValueAsString(Map.of("title", "Дефект", "description", "Описание"));
        String wrongTitle = MAPPER.writeValueAsString(Map.of("title", 123, "description", "Описание"));
        String wrongDescription = MAPPER.writeValueAsString(mapOfNullable("title", "Дефект", "description", null));
        String unknownTop = MAPPER.writeValueAsString(Map.of(
                "title", "Дефект", "description", "Описание", "unexpected", "value"));
        String legacyShape = MAPPER.writeValueAsString(mapOfNullable(
                "action", "DRAFT_BUG_REPORT", "bugReport", null, "missingFields", List.of()));
        respond(chatResponse(valid + " {}", CHAT_MODEL));
        respond(chatResponse(wrongTitle, CHAT_MODEL));
        respond(chatResponse(wrongDescription, CHAT_MODEL));
        respond(chatResponse(unknownTop, CHAT_MODEL));
        respond(chatResponse(legacyShape, CHAT_MODEL));

        for (int attempt = 0; attempt < 5; attempt++) {
            int caseNumber = attempt + 1;
            ProviderException exception = assertThrows(ProviderException.class, () -> provider.draft(
                    new DraftRequest("bug prompt", context("Дефект"), RequestType.BUG_REPORT),
                    Duration.ofMillis(300)), "Malformed draft case " + caseNumber);
            assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, exception.errorCode());
        }
        assertEquals(5, requests.size());
    }

    @Test
    @DisplayName("Cloud draft HTTP error и timeout не вызывают автоматических повторов")
    void draftFailuresAreUnavailableWithoutRetry() {
        respond(new StubResponse(503, "{}", Duration.ZERO));
        respond(new StubResponse(200, chatResponse("{}", CHAT_MODEL), Duration.ofMillis(900)));

        assertProviderError(ProviderErrorCode.PROVIDER_UNAVAILABLE, () -> provider.draft(
                new DraftRequest("bug prompt", context("Дефект"), RequestType.BUG_REPORT), Duration.ofMillis(300)));
        assertProviderError(ProviderErrorCode.PROVIDER_UNAVAILABLE, () -> provider.draft(
                new DraftRequest("bug prompt", context("Дефект"), RequestType.BUG_REPORT), Duration.ofMillis(100)));
        assertEquals(2, requests.size());
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 429, 500, 503})
    @DisplayName("HTTP 4xx/5xx Cloud дают один вызов и PROVIDER_UNAVAILABLE")
    void httpErrorsAreUnavailableWithoutRetry(int status) {
        respond(new StubResponse(status, "{\"error\":{\"message\":\"hidden\"}}", Duration.ZERO));

        assertProviderError(ProviderErrorCode.PROVIDER_UNAVAILABLE,
                () -> provider.classify(new ClassificationRequest("system", context("вопрос")),
                        Duration.ofMillis(300)));
        assertEquals(1, requests.size());
    }

    @Test
    @DisplayName("Read timeout Cloud даёт один вызов и PROVIDER_UNAVAILABLE")
    void timeoutIsUnavailableWithoutRetry() {
        respond(new StubResponse(200, chatResponse("{}", CHAT_MODEL), Duration.ofMillis(900)));

        assertProviderError(ProviderErrorCode.PROVIDER_UNAVAILABLE,
                () -> provider.classify(new ClassificationRequest("system", context("вопрос")),
                        Duration.ofMillis(100)));
        assertEquals(1, requests.size());
    }

    @Test
    @DisplayName("Два Cloud-вызова делят исходный deadline")
    void twoCallsShareOriginalDeadline() {
        Duration operationTimeout = Duration.ofMillis(500);
        properties.getAi().setReadTimeout(operationTimeout);
        provider = newProvider();
        long deadline = System.nanoTime() + operationTimeout.toNanos();
        String validClassification = validClassification();
        respond(new StubResponse(200, chatResponse(validClassification, CHAT_MODEL), Duration.ofMillis(200)));
        respond(new StubResponse(200, chatResponse(validClassification, CHAT_MODEL), Duration.ofMillis(800)));
        long started = System.nanoTime();

        assertProviderError(ProviderErrorCode.PROVIDER_UNAVAILABLE, () -> {
            provider.classify(new ClassificationRequest("system", context("первый")), remaining(deadline));
            provider.classify(new ClassificationRequest("system", context("второй")), remaining(deadline));
        });
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        assertTrue(elapsedMillis < 600, "Общий deadline не должен суммировать независимые read timeout: " + elapsedMillis);
        assertEquals(2, requests.size());
    }

    @Test
    @DisplayName("Журнал Cloud не содержит Authorization, API key и тексты сообщений")
    void logsContainNoSecretsOrMessageText(CapturedOutput output) {
        respond(chatResponse("{}", CHAT_MODEL));
        respond(chatResponse("{}", CHAT_MODEL));

        assertThrows(ProviderException.class, () -> provider.classify(
                new ClassificationRequest("system prompt", context("Секретный текст вопроса")),
                Duration.ofMillis(300)));
        assertThrows(ProviderException.class, () -> provider.draft(new DraftRequest("draft prompt",
                context("Секретный текст вопроса"), RequestType.BUG_REPORT), Duration.ofMillis(300)));

        assertFalse(output.toString().contains(API_KEY));
        assertFalse(output.toString().contains("Секретный текст вопроса"));
        assertFalse(output.toString().contains("Authorization"));
    }

    private Duration remaining(long deadline) {
        Duration remaining = Duration.ofNanos(deadline - System.nanoTime());
        return properties.getAi().getReadTimeout().compareTo(remaining) <= 0
                ? properties.getAi().getReadTimeout() : remaining;
    }

    private CloudRuAiProvider newProvider() {
        properties.getCloudRu().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
        properties.getCloudRu().setApiKey(API_KEY);
        properties.getCloudRu().setChatModel(CHAT_MODEL);
        properties.getCloudRu().setEmbeddingModel(EMBEDDING_MODEL);
        CloudRuFeignClient client = new CloudRuFeignConfig().cloudRuFeignClient(properties, MAPPER);
        return new CloudRuAiProvider(properties, client,
                new CloudRuRequestFactory(properties, MAPPER),
                new CloudRuResponseMapper(MAPPER),
                new CloudRuTimeoutPolicy(properties));
    }

    private DialogAiContext context(String text) {
        return new DialogAiContext(List.of(), new ScenarioState(null, false, 0), text);
    }

    private void respond(String body) {
        respond(new StubResponse(200, body, Duration.ZERO));
    }

    private void respond(StubResponse response) {
        responses.add(response);
    }

    private String chatResponse(String content, String model) {
        try {
            return MAPPER.writeValueAsString(Map.of(
                    "id", "chatcmpl-test", "object", "chat.completion", "created", 1, "model", model,
                    "choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                            "message", Map.of("role", "assistant", "content", content)))));
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private String embeddingResponse(List<IndexedVector> vectors, String model) {
        try {
            List<Map<String, Object>> data = vectors.stream()
                    .map(vector -> Map.<String, Object>of("object", "embedding", "index", vector.index(),
                            "embedding", vector.values()))
                    .toList();
            Map<String, Object> response = new HashMap<>();
            response.put("object", "list");
            response.put("data", data);
            if (model != null) {
                response.put("model", model);
            }
            response.put("usage", Map.of("prompt_tokens", 2, "total_tokens", 2));
            return MAPPER.writeValueAsString(response);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private String json(String value) {
        return value;
    }

    private float[] vector(float value) {
        float[] vector = new float[1024];
        Arrays.fill(vector, value);
        return vector;
    }

    private void assertProviderError(ProviderErrorCode code, Runnable call) {
        ProviderException exception = assertThrows(ProviderException.class, call::run);
        assertEquals(code, exception.errorCode());
    }

    private record StubResponse(int status, String body, Duration delay) {
    }

    private record CapturedRequest(String method, String path, String authorization, String body) {
    }

    private record IndexedVector(int index, float[] values) {
    }

    private String validClassification() {
        try {
            return MAPPER.writeValueAsString(mapOfNullable(
                    "intent", "CONSULTATION", "confidence", 0.9, "action", "ANSWER",
                    "searchQuery", "запрос", "clarificationQuestion", null,
                    "clarificationResult", "NOT_APPLICABLE", "requestConfirmation", "NOT_APPLICABLE",
                    "refusalReason", null));
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private Map<String, Object> mapOfNullable(Object... entries) {
        Map<String, Object> result = new HashMap<>();
        for (int index = 0; index < entries.length; index += 2) {
            result.put((String) entries[index], entries[index + 1]);
        }
        return result;
    }
}
