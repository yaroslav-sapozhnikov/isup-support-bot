package ru.erdc.isup.supportbot.message.model.record;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import ru.erdc.isup.supportbot.ai.model.record.ValidatedSource;
import ru.erdc.isup.supportbot.ai.prompt.PromptBundle;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.message.enumeration.AnswerType;
import ru.erdc.isup.supportbot.request.model.record.DraftGeneration;

/** Собранный приложением BOT-ответ и данные черновика до атомарного сохранения. */
public record BotResponse(
        String text,
        AnswerType answerType,
        Intent intent,
        BigDecimal confidence,
        Action action,
        String chatModel,
        PromptBundle promptBundle,
        List<UUID> knowledgeDocumentIds,
        RefusalReason refusalReason,
        ProviderErrorCode errorCode,
        List<ValidatedSource> sources,
        ScenarioTransition transition,
        DraftGeneration draftGeneration) {
    public BotResponse {
        knowledgeDocumentIds = knowledgeDocumentIds == null ? null : List.copyOf(knowledgeDocumentIds);
        sources = List.copyOf(sources);
    }

    public static BotResponse success(String text, Intent intent, BigDecimal confidence, Action action,
                                      String chatModel, PromptBundle promptBundle, List<UUID> knowledgeDocumentIds,
                                      RefusalReason refusalReason, List<ValidatedSource> sources,
                                      ScenarioTransition transition) {
        return success(text, intent, confidence, action, chatModel, promptBundle, knowledgeDocumentIds,
                refusalReason, sources, transition, null);
    }

    public static BotResponse success(String text, Intent intent, BigDecimal confidence, Action action,
                                      String chatModel, PromptBundle promptBundle, List<UUID> knowledgeDocumentIds,
                                      RefusalReason refusalReason, List<ValidatedSource> sources,
                                      ScenarioTransition transition, DraftGeneration draftGeneration) {
        AnswerType answerType = action == Action.REFUSE ? AnswerType.REFUSAL : AnswerType.AI;
        return new BotResponse(text, answerType, intent, confidence, action, chatModel, promptBundle,
                knowledgeDocumentIds, refusalReason, null, sources, transition, draftGeneration);
    }

    public static BotResponse error(ProviderErrorCode errorCode) {
        return new BotResponse("Сервис консультации временно недоступен. Повторите попытку позже.",
                AnswerType.ERROR, null, null, null, null, null, null, null, errorCode, List.of(), null, null);
    }
}
