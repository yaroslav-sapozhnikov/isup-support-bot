package ru.erdc.isup.supportbot.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Список подтверждённых обращений для специалиста.
 */
@Schema(description = "Список подтверждённых обращений для локального специалиста")
public record AdminRequestListReadDto(List<RequestReadDto> requests) {
}
