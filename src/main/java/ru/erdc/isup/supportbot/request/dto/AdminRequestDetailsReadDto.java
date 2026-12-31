package ru.erdc.isup.supportbot.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import ru.erdc.isup.supportbot.message.dto.MessageReadDto;

/**
 * Подтверждённое обращение и полная история его диалога.
 */
@Schema(description = "Подтверждённая редакция и полная история связанного диалога")
public record AdminRequestDetailsReadDto(
        RequestReadDto request,
        List<MessageReadDto> messages,
        ReporterContactReadDto reporterContact) {
}
