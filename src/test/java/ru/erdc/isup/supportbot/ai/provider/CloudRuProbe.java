package ru.erdc.isup.supportbot.ai.provider;



import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import feign.Request;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuTokenizeRequest;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import ru.erdc.isup.supportbot.ai.client.CloudRuFeignClient;
import ru.erdc.isup.supportbot.ai.config.CloudRuFeignConfig;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.model.record.SearchCandidate;
import ru.erdc.isup.supportbot.ai.prompt.PromptRegistry;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.knowledge.model.record.KnowledgeSearchResult;
import ru.erdc.isup.supportbot.request.model.record.DraftGeneration;
import ru.erdc.isup.supportbot.request.service.DraftService;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.message.model.record.ConsultationOutcome;
import ru.erdc.isup.supportbot.message.service.ConsultationService;
import ru.erdc.isup.supportbot.message.service.IntentService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ручной probe Cloud.ru; не входит в стандартный набор Surefire. */
class CloudRuProbe {
    private static final String APPROVED_TEXT = "Как заполнить ежемесячный отчёт в ИСУП?";
    private static final String SEARCH_QUERY = "порядок заполнения ежемесячного отчёта в ИСУП";
    private static final String QUERY_INPUT = "Instruct: Найди фрагмент инструкции ИСУП, который содержит ответ на вопрос\n"
            + "Query: " + SEARCH_QUERY;
    private static final String EMBEDDING_MODEL = "ai-sage/Giga-Embeddings-instruct-480M";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private int externalCalls;

    @Test
    void probeRealCloudProvider() throws Exception {
        String baseUrl = stripTrailingSlash(envOrDefault("CLOUD_RU_BASE_URL",
                "https://foundation-models.api.cloud.ru/v1"));
        String apiKey = requiredEnv("CLOUD_RU_API_KEY");
        String chatModel = requiredEnv("CLOUD_RU_CHAT_MODEL");
        SupportBotProperties properties = new SupportBotProperties();
        CloudRuAiProvider provider = provider(properties, baseUrl, apiKey, chatModel);
        PromptRegistry prompts = new PromptRegistry(new ClassPathResource("prompts/m3-v2/classification.md"),
                new ClassPathResource("prompts/m3-v2/consultation-answer.md"),
                new ClassPathResource("prompts/m3-v2/direct-answer.md"),
                new ClassPathResource("prompts/m3-v2/bug-report-draft.md"),
                new ClassPathResource("prompts/m3-v2/escalation-draft.md"));
        IntentService intentService = new IntentService(provider, prompts);
        DialogAiContext context = new DialogAiContext(List.of(), new ScenarioState(null, false, 0), APPROVED_TEXT);
        long deadline = System.nanoTime() + properties.getAi().getOperationTimeout().toNanos();

        externalCalls++;
        ClassificationResult classification = intentService.classify(context, remaining(deadline));
        assertNotNull(classification.chatModel());
        System.out.println("PROBE classification intent=" + classification.intent() + " action=" + classification.action()
                + " confidence=" + classification.confidence() + " chatModel=" + classification.chatModel());

        externalCalls++;
        int documentTokens = provider.countTokens(APPROVED_TEXT, remaining(deadline));
        assertTrue(documentTokens > 0);
        System.out.println("PROBE tokenCount embeddingText=" + documentTokens);

        externalCalls++;
        int queryTokens = provider.countTokens(QUERY_INPUT, remaining(deadline));
        assertTrue(queryTokens > 0);
        System.out.println("PROBE tokenCount instructQuery=" + queryTokens);

        externalCalls++;
        List<float[]> vectors = provider.embed(List.of(APPROVED_TEXT), remaining(deadline));
        assertEquals(1, vectors.size());
        assertEquals(1024, vectors.getFirst().length);
        System.out.println("PROBE embeddingModel=" + provider.descriptor().embeddingModel()
                + " dimensions=" + vectors.getFirst().length);

        if (classification.intent() == Intent.CONSULTATION && classification.action() == Action.ANSWER
                && classification.confidence().compareTo(new BigDecimal("0.70")) >= 0) {
            ConsultationService consultationService = new ConsultationService(provider, prompts, properties, MAPPER);
            externalCalls++;
            ConsultationOutcome outcome = consultationService.answerWithoutKnowledge(context, remaining(deadline));
            assertNotNull(outcome.chatModel());
            System.out.println("PROBE directResult=" + outcome.action() + " chatModel=" + outcome.chatModel()
                    + " sources=" + outcome.sources().size()
                    + " knowledgeDocuments=" + outcome.knowledgeDocumentIds().size());
        } else {
            System.out.println("PROBE directResult=NOT_REQUESTED classificationNotAnswer");
        }
        System.out.println("PROBE RESULT=PASS provider=CLOUD_RU externalCalls=" + externalCalls);
    }

    @Test
    void draftAndRagProbe() {
        String baseUrl = stripTrailingSlash(envOrDefault("CLOUD_RU_BASE_URL",
                "https://foundation-models.api.cloud.ru/v1"));
        String apiKey = requiredEnv("CLOUD_RU_API_KEY");
        String chatModel = requiredEnv("CLOUD_RU_CHAT_MODEL");
        SupportBotProperties properties = new SupportBotProperties();
        CloudRuAiProvider provider = provider(properties, baseUrl, apiKey, chatModel);
        PromptRegistry prompts = prompts();
        Duration timeout = Duration.ofSeconds(60);

        DialogAiContext bugContext = new DialogAiContext(List.of(), new ScenarioState(null, false, 0),
                "Отчёт не открывается. Нажимаю «Сформировать», появляется белый экран.");
        DraftGeneration bug = new DraftService(provider, prompts, properties, MAPPER)
                .generate(bugContext, RequestType.BUG_REPORT, timeout);
        assertNotNull(bug.data().title());
        assertNotNull(bug.data().description());

        DialogAiContext escalationContext = new DialogAiContext(List.of(), new ScenarioState(null, false, 0),
                "Нужен доступ к формированию ежемесячного отчёта, кнопка недоступна.");
        DraftGeneration escalation = new DraftService(provider, prompts, properties, MAPPER)
                .generate(escalationContext, RequestType.ESCALATION, timeout);
        assertNotNull(escalation.data().title());
        assertNotNull(escalation.data().description());

        UUID documentId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        String content = "## Срок отчёта\nЕжемесячный отчёт следует заполнить до 15 числа следующего месяца.";
        SearchCandidate candidate = new SearchCandidate(chunkId, documentId, 1, 0.91, "Срок отчёта", content);
        DialogAiContext question = new DialogAiContext(List.of(), new ScenarioState(null, false, 0),
                "До какого числа заполнять ежемесячный отчёт?");
        ConsultationOutcome outcome = new ConsultationService(provider, prompts, properties, MAPPER)
                .answer(question, new KnowledgeSearchResult(List.of(documentId), List.of(candidate), null), timeout);
        assertEquals(Action.ANSWER, outcome.action());
        assertFalse(outcome.sources().isEmpty());
        assertTrue(content.contains(outcome.sources().getFirst().quote()));

        System.out.println("PROBE draftBug=" + bug.action() + " chatModel=" + bug.chatModel());
        System.out.println("PROBE draftEscalation=" + escalation.action() + " chatModel=" + escalation.chatModel());
        System.out.println("PROBE ragSources=" + outcome.sources().size() + " knowledgeDocuments="
                + outcome.knowledgeDocumentIds().size());
        System.out.println("PROBE RESULT=PASS draftAndRag externalCalls=3");
    }

    @Test
    void embeddingOnlyProbe() {
        String baseUrl = stripTrailingSlash(envOrDefault("CLOUD_RU_BASE_URL",
                "https://foundation-models.api.cloud.ru/v1"));
        String apiKey = requiredEnv("CLOUD_RU_API_KEY");
        String chatModel = requiredEnv("CLOUD_RU_CHAT_MODEL");
        SupportBotProperties properties = new SupportBotProperties();
        CloudRuAiProvider provider = provider(properties, baseUrl, apiKey, chatModel);

        List<float[]> vectors = provider.embed(List.of(APPROVED_TEXT), Duration.ofSeconds(60));

        assertEquals(1, vectors.size());
        assertEquals(1024, vectors.getFirst().length);
        System.out.println("PROBE embeddingModel=" + provider.descriptor().embeddingModel()
                + " dimensions=" + vectors.getFirst().length);
        System.out.println("PROBE RESULT=PASS embeddingOnly externalCalls=1");
    }

    @Test
    void tokenizeOnlyProbe() throws Exception {
        String baseUrl = stripTrailingSlash(envOrDefault("CLOUD_RU_BASE_URL",
                "https://foundation-models.api.cloud.ru/v1"));
        String apiKey = requiredEnv("CLOUD_RU_API_KEY");
        SupportBotProperties properties = new SupportBotProperties();
        properties.getCloudRu().setBaseUrl(baseUrl);
        properties.getCloudRu().setApiKey(apiKey);
        CloudRuFeignClient client = new CloudRuFeignConfig().cloudRuFeignClient(properties, MAPPER);
        Request.Options options = new Request.Options(5, TimeUnit.SECONDS, 45, TimeUnit.SECONDS, false);
        System.out.println("PROBE tokenizeBaseUrl=" + baseUrl);
        int documentTokens;
        int queryTokens;
        try {
            documentTokens = client.tokenize(new CloudRuTokenizeRequest(EMBEDDING_MODEL, APPROVED_TEXT), options)
                    .count().intValueExact();
            queryTokens = client.tokenize(new CloudRuTokenizeRequest(EMBEDDING_MODEL, QUERY_INPUT), options)
                    .count().intValueExact();
        } catch (FeignException exception) {
            System.out.println("PROBE tokenizeHttpStatus=" + exception.status());
            throw exception;
        }
        assertTrue(documentTokens > 0);
        assertTrue(queryTokens > 0);
        System.out.println("PROBE tokenCount embeddingText=" + documentTokens);
        System.out.println("PROBE tokenCount instructQuery=" + queryTokens);
        System.out.println("PROBE RESULT=PASS tokenizeOnly");
    }

    private PromptRegistry prompts() {
        return new PromptRegistry(new ClassPathResource("prompts/m3-v2/classification.md"),
                new ClassPathResource("prompts/m3-v2/consultation-answer.md"),
                new ClassPathResource("prompts/m3-v2/direct-answer.md"),
                new ClassPathResource("prompts/m3-v2/bug-report-draft.md"),
                new ClassPathResource("prompts/m3-v2/escalation-draft.md"));
    }

    private CloudRuAiProvider provider(SupportBotProperties properties, String baseUrl,
                                       String apiKey, String chatModel) {
        properties.getCloudRu().setBaseUrl(baseUrl);
        properties.getCloudRu().setApiKey(apiKey);
        properties.getCloudRu().setChatModel(chatModel);
        properties.getCloudRu().setEmbeddingModel(EMBEDDING_MODEL);
        CloudRuFeignClient client = new CloudRuFeignConfig().cloudRuFeignClient(properties, MAPPER);
        return new CloudRuAiProvider(properties, client, new CloudRuRequestFactory(properties, MAPPER),
                new CloudRuResponseMapper(MAPPER), new CloudRuTimeoutPolicy(properties));
    }

    private Duration remaining(long deadline) {
        Duration remaining = Duration.ofNanos(deadline - System.nanoTime());
        assertFalse(remaining.isNegative() || remaining.isZero(), "Probe operation deadline exceeded");
        return remaining;
    }

    private String requiredEnv(String name) {
        String value = System.getenv(name);
        assertNotNull(value, name + " is required in the probe environment");
        assertFalse(value.isBlank(), name + " must not be blank");
        return value;
    }

    private String envOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }

    private String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
