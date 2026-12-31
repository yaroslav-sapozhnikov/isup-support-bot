package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Сохранённая пара USER → BOT и актуальные метаданные диалога. */
@Schema(description = "DTO сохранённой пары сообщений и метаданных диалога")
public record MessagePairReadDto(
        @Schema(description = "Актуальные метаданные диалога")
        DialogReadDto dialog,
        @Schema(description = "Ровно две сохранённые реплики в порядке USER → BOT")
        List<MessageReadDto> messages) {
}
