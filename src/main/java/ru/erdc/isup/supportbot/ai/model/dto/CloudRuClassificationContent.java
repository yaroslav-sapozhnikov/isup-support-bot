package ru.erdc.isup.supportbot.ai.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.enumeration.RequestConfirmation;

/** Типизированное содержимое классификации Cloud. */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Классификация намерения от модели")
public record CloudRuClassificationContent(
        @Schema(description = "Намерение") Intent intent,
        @Schema(description = "Уверенность") BigDecimal confidence,
        @Schema(description = "Действие") Action action,
        @Schema(description = "Поисковый запрос") String searchQuery,
        @Schema(description = "Уточняющий вопрос") String clarificationQuestion,
        @Schema(description = "Результат уточнения") ClarificationResult clarificationResult,
        @Schema(description = "Подтверждение обращения") RequestConfirmation requestConfirmation,
        @Schema(description = "Причина отказа") RefusalReason refusalReason) {
}
