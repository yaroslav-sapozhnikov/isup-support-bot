package ru.erdc.isup.supportbot.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Ответ embeddings Cloud. */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Ответ embeddings")
public record CloudRuEmbeddingResponse(
        @Schema(description = "Фактическая модель") String model,
        @Schema(description = "Векторы") List<CloudRuEmbeddingData> data) {
}
