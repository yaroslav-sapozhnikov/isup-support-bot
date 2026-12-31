package ru.erdc.isup.supportbot.ai.client.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/** Требуемый формат chat-ответа. */
@Schema(description = "Формат структурированного ответа")
public record CloudRuResponseFormat(
        @Schema(description = "Тип формата") String type,
        @JsonProperty("json_schema") @Schema(description = "JSON Schema") CloudRuJsonSchema jsonSchema) {
}
