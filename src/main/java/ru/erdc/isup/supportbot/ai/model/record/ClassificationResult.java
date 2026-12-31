package ru.erdc.isup.supportbot.ai.model.record;

import java.math.BigDecimal;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.enumeration.RequestConfirmation;

/**
 * Результат классификации с действием и поисковым запросом.
 * @param intent Намерение пользователя.
 * @param confidence Уверенность классификатора.
 * @param action Действие модели или приложения.
 * @param searchQuery Автономный поисковый запрос.
 * @param clarificationQuestion Уточняющий вопрос.
 * @param clarificationResult Результат уточнения.
 * @param requestConfirmation Ответ на предложение создать обращение.
 * @param refusalReason Безопасная причина отказа.
 * @param chatModel Фактическая или настроенная chat-модель.
 */
public record ClassificationResult(
        Intent intent,
        BigDecimal confidence,
        Action action,
        String searchQuery,
        String clarificationQuestion,
        ClarificationResult clarificationResult,
        RequestConfirmation requestConfirmation,
        RefusalReason refusalReason,
        String chatModel) {
    /** Создаёт классификацию вне ожидания согласия на обращение. */
    public ClassificationResult(Intent intent, BigDecimal confidence, Action action, String searchQuery,
                                String clarificationQuestion, ClarificationResult clarificationResult,
                                RefusalReason refusalReason, String chatModel) {
        this(intent, confidence, action, searchQuery, clarificationQuestion, clarificationResult,
                RequestConfirmation.NOT_APPLICABLE, refusalReason, chatModel);
    }
}
