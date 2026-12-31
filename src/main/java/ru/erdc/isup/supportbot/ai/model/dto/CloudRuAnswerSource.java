package ru.erdc.isup.supportbot.ai.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** Источник в типизированном ответе Cloud. */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Источник ответа модели")
public record CloudRuAnswerSource(
        @Schema(description = "ID фрагмента") UUID chunkId,
        @Schema(description = "Цитата") String quote) {
}
