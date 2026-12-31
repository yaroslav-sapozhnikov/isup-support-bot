package ru.erdc.isup.supportbot.message.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.EnumSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationRequest;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.prompt.PromptRegistry;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.enumeration.RequestConfirmation;

/** Выполняет одну классификацию и проверяет structured output до маршрутизации. */
@Service
@RequiredArgsConstructor
public class IntentService {
    /** Минимальная уверенность, при которой действие модели выполняется без уточнения. */
    private static final BigDecimal CONFIDENCE_THRESHOLD = new BigDecimal("0.70");
    private static final String FALLBACK_QUESTION = "Уточните, пожалуйста, что именно вы хотите узнать об ИСУП?";

    private final AiProvider provider;
    private final PromptRegistry promptRegistry;

    /** Классифицирует намерение и ответ на предложение обращения. */
    public ClassificationResult classify(DialogAiContext context, Duration timeout) {
        ClassificationResult result = provider.classify(
                new ClassificationRequest(promptRegistry.bundle().classificationPrompt(), context), timeout);
        validate(result, context);
        boolean confident = isConfident(result);
        Action action = confident ? result.action() : Action.ASK_CLARIFICATION;
        RequestConfirmation confirmation = context.state().awaitingRequestConfirmation() && !confident
                ? RequestConfirmation.UNCLEAR : result.requestConfirmation();
        boolean failedClarification = isFailedClarification(context, result);
        String question = action == Action.ASK_CLARIFICATION || failedClarification
                ? question(result.clarificationQuestion()) : null;
        String searchQuery = action == Action.ANSWER && result.intent() == Intent.CONSULTATION && !failedClarification
                ? result.searchQuery().trim() : null;
        RefusalReason refusalReason = action == Action.REFUSE ? result.refusalReason() : null;
        return new ClassificationResult(result.intent(), result.confidence(), action, searchQuery,
                question, result.clarificationResult(), confirmation, refusalReason, result.chatModel());
    }

    /** Проверяет порог уверенности классификации. */
    public boolean isConfident(ClassificationResult result) {
        return result.confidence().compareTo(CONFIDENCE_THRESHOLD) >= 0;
    }

    private void validate(ClassificationResult result, DialogAiContext context) {
        if (hasMissingRequiredFields(result)) {
            throw ProviderException.invalidResponse("В ответе отсутствуют обязательные поля классификации");
        }
        if (hasInvalidConfidence(result.confidence())) {
            throw ProviderException.invalidResponse("Уверенность классификации должна быть от 0 до 1");
        }
        if (context.state().awaitingRequestConfirmation()) {
            validateConfirmation(result, context.state().scenarioIntent());
        } else {
            validateAction(result.intent(), result.action());
            if (result.requestConfirmation() != RequestConfirmation.NOT_APPLICABLE) {
                throw ProviderException.invalidResponse("Подтверждение обращения не ожидалось в текущем состоянии");
            }
        }
        if (!context.state().awaitingClarification()
                && result.clarificationResult() != ClarificationResult.NOT_APPLICABLE) {
            throw ProviderException.invalidResponse("Результат уточнения не соответствует состоянию диалога");
        }
        if (result.clarificationQuestion() != null && result.clarificationQuestion().length() > 1000) {
            throw ProviderException.invalidResponse("Уточняющий вопрос превышает 1000 символов");
        }
        validateRefusal(result);
        if (requiresSearchQuery(result, context) && hasInvalidSearchQuery(result.searchQuery())) {
            throw ProviderException.invalidResponse(
                    "Для консультации требуется поисковый запрос длиной от 1 до 500 символов");
        }
    }

    private boolean hasMissingRequiredFields(ClassificationResult result) {
        return result == null || result.intent() == null || result.confidence() == null || result.action() == null
                || result.clarificationResult() == null || result.requestConfirmation() == null;
    }

    private boolean hasInvalidConfidence(BigDecimal confidence) {
        return !Double.isFinite(confidence.doubleValue()) || confidence.compareTo(BigDecimal.ZERO) < 0
                || confidence.compareTo(BigDecimal.ONE) > 0;
    }

    private void validateRefusal(ClassificationResult result) {
        if (result.action() == Action.REFUSE && result.refusalReason() != RefusalReason.OUT_OF_SCOPE) {
            throw ProviderException.invalidResponse("Для отказа требуется причина OUT_OF_SCOPE");
        }
        if (result.action() != Action.REFUSE && result.refusalReason() != null) {
            throw ProviderException.invalidResponse("Причина отказа допустима только для действия REFUSE");
        }
    }

    private boolean requiresSearchQuery(ClassificationResult result, DialogAiContext context) {
        return result.intent() == Intent.CONSULTATION && isConfident(result) && result.action() == Action.ANSWER
                && !isFailedClarification(context, result);
    }

    private boolean hasInvalidSearchQuery(String query) {
        return query == null || query.isBlank() || query.trim().length() > 500;
    }

    private void validateConfirmation(ClassificationResult result, Intent scenarioIntent) {
        if (result.requestConfirmation() == RequestConfirmation.NOT_APPLICABLE || result.intent() != scenarioIntent) {
            throw ProviderException.invalidResponse("Намерение и подтверждение не соответствуют текущему обращению");
        }
        Action expectedAction = switch (result.requestConfirmation()) {
            case CONFIRMED -> scenarioIntent == Intent.BUG_REPORT ? Action.DRAFT_BUG_REPORT : Action.DRAFT_ESCALATION;
            case REJECTED -> Action.ANSWER;
            case UNCLEAR -> Action.ASK_CLARIFICATION;
            case NOT_APPLICABLE -> throw ProviderException.invalidResponse("Подтверждение обращения отсутствует");
        };
        if (result.action() != expectedAction) {
            throw ProviderException.invalidResponse("Действие не соответствует ответу на предложение обращения");
        }
    }

    private boolean isFailedClarification(DialogAiContext context, ClassificationResult result) {
        return context.state().awaitingClarification()
                && result.clarificationResult() == ClarificationResult.FAILED;
    }

    private void validateAction(Intent intent, Action action) {
        boolean valid = switch (intent) {
            case CONSULTATION -> EnumSet.of(Action.ANSWER, Action.ASK_CLARIFICATION).contains(action);
            case BUG_REPORT -> EnumSet.of(Action.DRAFT_BUG_REPORT, Action.ASK_CLARIFICATION).contains(action);
            case ESCALATION -> EnumSet.of(Action.DRAFT_ESCALATION, Action.ASK_CLARIFICATION).contains(action);
            case CLARIFICATION -> EnumSet.of(Action.ASK_CLARIFICATION, Action.REFUSE).contains(action);
        };
        if (!valid) {
            throw ProviderException.invalidResponse("Действие не соответствует распознанному намерению");
        }
    }

    private String question(String question) {
        return question == null || question.isBlank() ? FALLBACK_QUESTION : question.trim();
    }
}
