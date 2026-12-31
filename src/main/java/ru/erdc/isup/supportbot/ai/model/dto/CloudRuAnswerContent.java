package ru.erdc.isup.supportbot.ai.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;

/** Типизированное содержимое консультационного ответа Cloud. */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Консультационный ответ модели")
public record CloudRuAnswerContent(
        @Schema(description = "Действие") Action action,
        @Schema(description = "Текст ответа") String answer,
        @Schema(description = "Источники") List<CloudRuAnswerSource> sources,
        @Schema(description = "Причина отказа") RefusalReason refusalReason) {
}
