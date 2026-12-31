package ru.erdc.isup.supportbot.ai.client.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/** Описание JSON Schema структурированного ответа. */
@Schema(description = "JSON Schema ответа модели")
public record CloudRuJsonSchema(
        @Schema(description = "Имя схемы") String name,
        @Schema(description = "Схема объекта") Map<String, Object> schema,
        @Schema(description = "Строгое соответствие") boolean strict) {
}
