package ru.erdc.isup.supportbot.message.service;



import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.prompt.PromptRegistry;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.enumeration.RequestConfirmation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Валидация классификации намерений")
class IntentServiceTest {

    private ScriptedAiProvider provider;
    private IntentService service;

    @BeforeEach
    void setUp() {
        provider = new ScriptedAiProvider();
        service = new IntentService(provider, promptRegistry());
    }

    @Test
    @DisplayName("Допускаются четыре intent с согласованными действиями")
    void fourIntentsAreAccepted() {
        provider.scriptClassification(result(Intent.CONSULTATION, "0.91", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.BUG_REPORT, "0.91", Action.DRAFT_BUG_REPORT, null,
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.ESCALATION, "0.91", Action.DRAFT_ESCALATION, null,
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CLARIFICATION, "0.91", Action.REFUSE, null,
                ClarificationResult.NOT_APPLICABLE, RefusalReason.OUT_OF_SCOPE));

        assertEquals(Intent.CONSULTATION, classify().intent());
        assertEquals(Intent.BUG_REPORT, classify().intent());
        assertEquals(Intent.ESCALATION, classify().intent());
        assertEquals(Intent.CLARIFICATION, classify().intent());
    }

    @Test
    @DisplayName("Границы confidence 0 и 1 допускаются, 0.699 не округляется до порога")
    void confidenceBoundariesAndPrecisionArePreserved() {
        provider.scriptClassification(result(Intent.CONSULTATION, "0", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "0.699", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "0.70", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "1", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));

        assertEquals(Action.ASK_CLARIFICATION, classify().action());
        ClassificationResult belowThreshold = classify();
        assertEquals(new BigDecimal("0.699"), belowThreshold.confidence());
        assertEquals(Action.ASK_CLARIFICATION, belowThreshold.action());
        assertEquals(Action.ANSWER, classify().action());
        assertEquals(Action.ANSWER, classify().action());
    }

    @Test
    @DisplayName("Обязательные поля и диапазон confidence проверяются до маршрутизации")
    void requiredFieldsAndConfidenceRangeAreValidated() {
        provider.scriptClassification(result(null, "0.9", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, null, Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "0.9", null, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "0.9", Action.ANSWER, "запрос", null, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "-0.01", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "1.01", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));

        for (int index = 0; index < 6; index++) {
            assertInvalid();
        }
    }

    @Test
    @DisplayName("Confident CONSULTATION требует searchQuery длиной 1…500 после trim")
    void confidentConsultationRequiresBoundedSearchQuery() {
        provider.scriptClassification(result(Intent.CONSULTATION, "0.9", Action.ANSWER, null,
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "0.9", Action.ANSWER, "  ",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "0.9", Action.ANSWER, "я".repeat(501),
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CONSULTATION, "0.9", Action.ANSWER, "  запрос  ",
                ClarificationResult.NOT_APPLICABLE, null));

        assertInvalid();
        assertInvalid();
        assertInvalid();
        assertEquals("запрос", classify().searchQuery());
    }

    @Test
    @DisplayName("При низкой уверенности searchQuery не требуется и поисковое действие заменяется ASK")
    void lowConfidenceDoesNotRequireSearchQuery() {
        provider.scriptClassification(result(Intent.CONSULTATION, "0.699", Action.ANSWER, null,
                ClarificationResult.NOT_APPLICABLE, null));

        ClassificationResult result = classify();

        assertEquals(Action.ASK_CLARIFICATION, result.action());
        assertNull(result.searchQuery());
        assertTrue(result.clarificationQuestion().endsWith("?"));
    }

    @Test
    @DisplayName("ASK получает один безопасный fallback-вопрос, слишком длинный вопрос отклоняется")
    void clarificationQuestionIsBoundedAndHasFallback() {
        provider.scriptClassification(result(Intent.CLARIFICATION, "0.9", Action.ASK_CLARIFICATION, null,
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CLARIFICATION, "0.9", Action.ASK_CLARIFICATION, null,
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(new ClassificationResult(Intent.CLARIFICATION, new BigDecimal("0.9"),
                Action.ASK_CLARIFICATION, null, "я".repeat(1001), ClarificationResult.NOT_APPLICABLE, null, "Stub"));

        String firstFallback = classify().clarificationQuestion();
        String secondFallback = classify().clarificationQuestion();
        assertEquals(firstFallback, secondFallback);
        assertTrue(firstFallback.endsWith("?"));
        assertInvalid();
    }

    @Test
    @DisplayName("Противоречия intent/action и refusalReason отклоняются")
    void intentActionAndRefusalConflictsAreRejected() {
        provider.scriptClassification(result(Intent.CONSULTATION, "0.9", Action.DRAFT_BUG_REPORT, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.BUG_REPORT, "0.9", Action.ANSWER, null,
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.ESCALATION, "0.9", Action.REFUSE, null,
                ClarificationResult.NOT_APPLICABLE, RefusalReason.OUT_OF_SCOPE));
        provider.scriptClassification(result(Intent.CLARIFICATION, "0.9", Action.ANSWER, null,
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CLARIFICATION, "0.9", Action.REFUSE, null,
                ClarificationResult.NOT_APPLICABLE, RefusalReason.LOW_SIMILARITY));
        provider.scriptClassification(result(Intent.CONSULTATION, "0.9", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, RefusalReason.OUT_OF_SCOPE));

        for (int index = 0; index < 6; index++) {
            assertInvalid();
        }
    }

    @Test
    @DisplayName("Без ожидания уточнения допустим только NOT_APPLICABLE")
    void clarificationResultMustMatchAwaitingState() {
        provider.scriptClassification(result(Intent.CLARIFICATION, "0.9", Action.ASK_CLARIFICATION, null,
                ClarificationResult.RESOLVED, null));
        provider.scriptClassification(result(Intent.CLARIFICATION, "0.9", Action.ASK_CLARIFICATION, null,
                ClarificationResult.FAILED, null));

        assertInvalid();
        assertInvalid();
    }

    @Test
    @DisplayName("Диагностика называет нарушенное правило clarificationResult")
    void diagnosticsIdentifyClarificationStateRule() {
        provider.scriptClassification(result(Intent.CLARIFICATION, "0.9", Action.ASK_CLARIFICATION, null,
                ClarificationResult.RESOLVED, null));

        ProviderException exception = assertThrows(ProviderException.class, this::classify);

        assertEquals("PROVIDER_INVALID_RESPONSE:Результат уточнения не соответствует состоянию диалога",
                exception.getMessage());
    }

    @Test
    @DisplayName("При ожидании уточнения RESOLVED, FAILED и NOT_APPLICABLE сохраняются")
    void awaitingStateAcceptsAllClarificationResults() {
        DialogAiContext awaiting = new DialogAiContext(List.of(),
                new ScenarioState(Intent.CONSULTATION, true, 1), "ответ");
        for (ClarificationResult clarificationResult : ClarificationResult.values()) {
            provider.scriptClassification(result(Intent.CLARIFICATION, "0.9", Action.ASK_CLARIFICATION, null,
                    clarificationResult, null));
            assertEquals(clarificationResult, service.classify(awaiting, Duration.ofSeconds(1)).clarificationResult());
        }
    }

    @Test
    @DisplayName("Low-confidence override применяется к ANSWER, DRAFT и REFUSE без RAG")
    void lowConfidenceOverridesEveryActionExceptAsk() {
        provider.scriptClassification(result(Intent.CONSULTATION, "0.69", Action.ANSWER, "запрос",
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.BUG_REPORT, "0.69", Action.DRAFT_BUG_REPORT, null,
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.ESCALATION, "0.69", Action.DRAFT_ESCALATION, null,
                ClarificationResult.NOT_APPLICABLE, null));
        provider.scriptClassification(result(Intent.CLARIFICATION, "0.69", Action.REFUSE, null,
                ClarificationResult.NOT_APPLICABLE, RefusalReason.OUT_OF_SCOPE));

        for (int index = 0; index < 4; index++) {
            ClassificationResult result = classify();
            assertEquals(Action.ASK_CLARIFICATION, result.action());
            assertNull(result.searchQuery());
            assertNull(result.refusalReason());
        }
    }

    @Test
    void pendingConfirmationIsValidatedAndPreserved() {
        provider.scriptClassification(new ClassificationResult(Intent.BUG_REPORT, new BigDecimal("0.91"),
                Action.DRAFT_BUG_REPORT, null, null, ClarificationResult.NOT_APPLICABLE,
                RequestConfirmation.CONFIRMED, null, "Stub"));
        DialogAiContext context = new DialogAiContext(List.of(),
                new ScenarioState(Intent.BUG_REPORT, false, true, 0), "Да");

        ClassificationResult result = service.classify(context, Duration.ofSeconds(1));

        assertEquals(RequestConfirmation.CONFIRMED, result.requestConfirmation());
        assertEquals(Action.DRAFT_BUG_REPORT, result.action());
    }

    @Test
    void lowConfidenceConfirmationBecomesUnclear() {
        provider.scriptClassification(new ClassificationResult(Intent.BUG_REPORT, new BigDecimal("0.42"),
                Action.DRAFT_BUG_REPORT, null, null, ClarificationResult.NOT_APPLICABLE,
                RequestConfirmation.CONFIRMED, null, "Stub"));
        DialogAiContext context = new DialogAiContext(List.of(),
                new ScenarioState(Intent.BUG_REPORT, false, true, 0), "Наверное, да");

        ClassificationResult result = service.classify(context, Duration.ofSeconds(1));

        assertEquals(RequestConfirmation.UNCLEAR, result.requestConfirmation());
        assertEquals(Action.ASK_CLARIFICATION, result.action());
    }

    @Test
    void confirmationOutsidePendingStateIsRejected() {
        provider.scriptClassification(new ClassificationResult(Intent.BUG_REPORT, BigDecimal.ONE,
                Action.DRAFT_BUG_REPORT, null, null, ClarificationResult.NOT_APPLICABLE,
                RequestConfirmation.CONFIRMED, null, "Stub"));

        ProviderException error = assertThrows(ProviderException.class, this::classify);

        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, error.errorCode());
    }

    @Test
    @DisplayName("Ошибка провайдера не заменяется классификацией или уточнением")
    void providerErrorIsPropagated() {
        provider.scriptClassificationError(ProviderErrorCode.PROVIDER_UNAVAILABLE);

        ProviderException exception = assertThrows(ProviderException.class, this::classify);
        assertEquals(ProviderErrorCode.PROVIDER_UNAVAILABLE, exception.errorCode());
    }

    private ClassificationResult classify() {
        return service.classify(new DialogAiContext(List.of(), new ScenarioState(null, false, 0), "вопрос"),
                Duration.ofSeconds(1));
    }

    private void assertInvalid() {
        ProviderException exception = assertThrows(ProviderException.class, this::classify);
        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, exception.errorCode());
    }

    private ClassificationResult result(Intent intent, String confidence, Action action, String query,
                                        ClarificationResult clarificationResult, RefusalReason refusalReason) {
        return new ClassificationResult(intent, confidence == null ? null : new BigDecimal(confidence), action,
                query, action == Action.ASK_CLARIFICATION ? "Что нужно уточнить?" : null,
                clarificationResult, refusalReason, "Stub");
    }

    private PromptRegistry promptRegistry() {
        return new PromptRegistry(resource("classification.md"), resource("answer.md"), resource("direct-answer.md"),
                resource("bug-report-draft.md"), resource("escalation-draft.md"));
    }

    private Resource resource(String name) {
        return new ByteArrayResource("prompt".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return name;
            }
        };
    }
}
