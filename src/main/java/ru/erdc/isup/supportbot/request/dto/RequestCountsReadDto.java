package ru.erdc.isup.supportbot.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Количество обращений по типам за один период. */
@Schema(description = "Количество обращений за период")
public record RequestCountsReadDto(
        @Schema(description = "Всего") long total,
        @Schema(description = "Баг-репорты") long bugReports,
        @Schema(description = "Эскалации") long escalations) {

    /** Собирает общее число из двух категорий. */
    public static RequestCountsReadDto of(long bugReports, long escalations) {
        return new RequestCountsReadDto(bugReports + escalations, bugReports, escalations);
    }
}
