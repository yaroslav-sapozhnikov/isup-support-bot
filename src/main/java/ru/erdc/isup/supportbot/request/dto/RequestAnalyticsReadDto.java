package ru.erdc.isup.supportbot.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Девять показателей подтверждённых обращений. */
@Schema(description = "Аналитика подтверждённых обращений")
public record RequestAnalyticsReadDto(
        @Schema(description = "За всё время") RequestCountsReadDto allTime,
        @Schema(description = "За последние 24 часа") RequestCountsReadDto last24Hours,
        @Schema(description = "За последние 30 дней") RequestCountsReadDto last30Days) {
}
