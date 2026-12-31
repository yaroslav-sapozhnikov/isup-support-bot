package ru.erdc.isup.supportbot.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Список диалогов текущего владельца.
 */
@Schema(description = "DTO списка диалогов текущего пользователя")
public record DialogListReadDto(
        @Schema(description = "Активные и завершённые диалоги по убыванию последней активности")
        List<DialogReadDto> dialogs) {
}
