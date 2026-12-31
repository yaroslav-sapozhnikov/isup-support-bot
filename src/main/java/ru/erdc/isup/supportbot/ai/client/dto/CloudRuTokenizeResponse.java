package ru.erdc.isup.supportbot.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** Ответ подсчёта токенов Cloud. */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Ответ tokenize")
public record CloudRuTokenizeResponse(
        @Schema(description = "Количество токенов") BigDecimal count) {
}
