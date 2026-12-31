package ru.erdc.isup.supportbot.ai.provider;


import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import ru.erdc.isup.supportbot.ai.model.record.AnswerRequest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationRequest;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.model.record.DraftRequest;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;

@DisplayName("Детерминированный test-only AI-провайдер")
class ScriptedAiProviderTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(1);
    private final ScriptedAiProvider provider = new ScriptedAiProvider();

    @AfterEach
    void resetProvider() {
        provider.reset();
    }

    @Test
    @DisplayName("Дескриптор явно обозначает тестовый источник и размерность embeddings")
    void descriptorIdentifiesScriptedProvider() {
        var descriptor = provider.descriptor();

        assertEquals(EmbeddingProvider.STUB, descriptor.embeddingProvider());
        assertEquals("Embeddings-2", descriptor.embeddingModel());
        assertEquals(1024, descriptor.embeddingDimensions());
        assertEquals("Stub", descriptor.configuredChatModel());
    }

    @Test
    @DisplayName("Без fixtures разные русские вопросы получают одинаковую классификацию")
    void withoutFixturesProviderDoesNotAnalyzeRussianText() {
        ClassificationResult first = provider.classify(
                new ClassificationRequest("system", context("Как заполнить отчёт?")), TIMEOUT);
        ClassificationResult second = provider.classify(
                new ClassificationRequest("system", context("Как получить доступ?")), TIMEOUT);

        assertEquals(first, second);
        assertEquals(Intent.CLARIFICATION, first.intent());
        assertEquals(Action.ASK_CLARIFICATION, first.action());
        assertEquals(ClarificationResult.NOT_APPLICABLE, first.clarificationResult());
    }

    @Test
    @DisplayName("Эмбеддинги по умолчанию ненулевые, конечные и сохраняют порядок batch")
    void defaultEmbeddingsAreFiniteNonzeroAndOrdered() {
        List<float[]> batch = provider.embed(List.of("первый", "второй"), TIMEOUT);

        assertEquals(2, batch.size());
        for (float[] vector : batch) {
            assertEquals(1024, vector.length);
            boolean nonzero = false;
            for (float coordinate : vector) {
                assertTrue(Float.isFinite(coordinate));
                nonzero |= coordinate != 0;
            }
            assertTrue(nonzero);
        }
        assertArrayEquals(provider.embed(List.of("первый"), TIMEOUT).getFirst(), batch.get(0));
        assertArrayEquals(provider.embed(List.of("второй"), TIMEOUT).getFirst(), batch.get(1));
    }

    @Test
    @DisplayName("Scripted classification, answer и token counts возвращаются строго по очереди")
    void scriptedResultsAreReturnedInOrder() {
        ClassificationResult classification = new ClassificationResult(Intent.CONSULTATION,
                new BigDecimal("0.91"), Action.ANSWER, "срок отчёта", null,
                ClarificationResult.NOT_APPLICABLE, null, "Stub");
        AnswerResult answer = new AnswerResult(Action.REFUSE, "Нет основания", List.of(),
                RefusalReason.MODEL_NO_SUPPORT, "Stub");
        provider.scriptClassification(classification);
        provider.scriptAnswer(answer);
        provider.scriptTokenCount(17);
        provider.scriptTokenCount(23);

        assertSame(classification, provider.classify(new ClassificationRequest("system", context("вопрос")), TIMEOUT));
        assertSame(answer, provider.answer(new AnswerRequest("system", context("вопрос"), List.of()), TIMEOUT));
        assertEquals(17, provider.countTokens("первый", TIMEOUT));
        assertEquals(23, provider.countTokens("второй", TIMEOUT));
    }

    @Test
    @DisplayName("Scripted ошибки сохраняют безопасный код, reset восстанавливает default")
    void scriptedErrorsHaveSafeCodesAndResetRestoresDefaultBehavior() {
        provider.scriptClassificationError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE);
        provider.scriptAnswerError(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        provider.scriptTokenCountError(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        provider.scriptEmbeddingError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE);

        ProviderException classification = assertThrows(ProviderException.class,
                () -> provider.classify(new ClassificationRequest("system", context("вопрос")), TIMEOUT));
        ProviderException answer = assertThrows(ProviderException.class,
                () -> provider.answer(new AnswerRequest("system", context("вопрос"), List.of()), TIMEOUT));
        ProviderException tokens = assertThrows(ProviderException.class,
                () -> provider.countTokens("вопрос", TIMEOUT));
        ProviderException embedding = assertThrows(ProviderException.class,
                () -> provider.embed(List.of("вопрос"), TIMEOUT));
        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, classification.errorCode());
        assertEquals(ProviderErrorCode.PROVIDER_UNAVAILABLE, answer.errorCode());
        assertEquals(ProviderErrorCode.PROVIDER_UNAVAILABLE, tokens.errorCode());
        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, embedding.errorCode());

        provider.reset();
        assertEquals(Intent.CLARIFICATION, provider.classify(
                new ClassificationRequest("system", context("вопрос")), TIMEOUT).intent());
    }

    @Test
    @DisplayName("Latch удерживает классификацию между reservation и finalization")
    void classificationCanBeHeldAndReleased() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        provider.blockClassification(entered, release);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ClassificationResult> result = executor.submit(() -> provider.classify(
                    new ClassificationRequest("system", context("вопрос")), TIMEOUT));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertFalse(result.isDone());
            release.countDown();
            assertEquals(Intent.CLARIFICATION, result.get(2, TimeUnit.SECONDS).intent());
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Scripted drafts возвращаются по очереди с исходным request и счётчиком")
    void scriptedDraftsPreserveRequestAndOrder() {
        DraftResult draft = new DraftResult(new RequestData("Обращение", "Текст обращения"), "Stub");
        DraftRequest request = new DraftRequest("draft prompt", context("Нужен специалист"), RequestType.ESCALATION);
        provider.scriptDraft(draft);

        assertSame(draft, provider.draft(request, TIMEOUT));
        assertSame(request, provider.lastDraftRequest());
        assertEquals(1, provider.draftCalls());
    }

    @Test
    @DisplayName("Ошибка draft имеет безопасный код и очищается reset")
    void scriptedDraftErrorAndResetAreDeterministic() {
        provider.scriptDraftError(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        DraftRequest request = new DraftRequest("draft prompt", context("Дефект"), RequestType.BUG_REPORT);

        ProviderException error = assertThrows(ProviderException.class, () -> provider.draft(request, TIMEOUT));

        assertEquals(ProviderErrorCode.PROVIDER_UNAVAILABLE, error.errorCode());
        provider.reset();
        assertEquals(0, provider.draftCalls());
        assertEquals(null, provider.lastDraftRequest());
    }

    @Test
    @DisplayName("Состояние сценария отклоняет CLARIFICATION и счётчик вне диапазона 0…3")
    void scenarioStateRejectsInvalidIntentAndFailures() {
        assertThrows(IllegalArgumentException.class,
                () -> new ScenarioState(Intent.CLARIFICATION, false, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new ScenarioState(Intent.CONSULTATION, true, -1));
        assertThrows(IllegalArgumentException.class,
                () -> new ScenarioState(Intent.CONSULTATION, true, 4));
    }

    private DialogAiContext context(String text) {
        return new DialogAiContext(List.of(), new ScenarioState(null, false, 0), text);
    }
}
