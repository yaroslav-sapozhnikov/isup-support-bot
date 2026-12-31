package ru.erdc.isup.supportbot.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Типизированный черновик обращения от Cloud. */
@Schema(description = "Черновик обращения от модели")
public record CloudRuDraftContent(
        @Schema(description = "Заголовок") String title,
        @Schema(description = "Markdown-описание") String description) {
}
