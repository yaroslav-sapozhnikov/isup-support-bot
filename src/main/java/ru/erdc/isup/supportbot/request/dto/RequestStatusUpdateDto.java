package ru.erdc.isup.supportbot.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;

/**
 * Новый рабочий статус подтверждённого обращения.
 * @param status Текущее состояние сущности.
 */
@Schema(description = "Новый рабочий статус подтверждённой записи")
public record RequestStatusUpdateDto(
        @NotNull @Schema(description = "PENDING, IN_PROGRESS, RESOLVED или CANCELLED") RequestStatus status) {
}
