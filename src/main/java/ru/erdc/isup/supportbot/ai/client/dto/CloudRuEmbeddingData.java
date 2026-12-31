package ru.erdc.isup.supportbot.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;

/** Один вектор в ответе embeddings. */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Вектор embeddings")
public record CloudRuEmbeddingData(
        @Schema(description = "Индекс входного текста") int index,
        @Schema(description = "Координаты вектора") float[] embedding) {
}
