package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.UUID;

/** Проверенный источник BOT-ответа. */
@Schema(description = "Проверенный источник BOT-ответа")
public record MessageSourceReadDto(
        @Schema(description = "Идентификатор исходного чанка") UUID chunkId,
        @Schema(description = "Ранг в точном поиске", example = "1") int rank,
        @Schema(description = "Косинусное сходство", example = "0.81") BigDecimal similarity,
        @Schema(description = "Дословная цитата из content") String quote,
        @Schema(description = "Идентификатор документа") UUID documentId,
        @Schema(description = "Название документа") String documentTitle,
        @Schema(description = "Путь заголовков раздела") String sectionTitle) {
}
