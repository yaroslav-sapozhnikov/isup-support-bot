package ru.erdc.isup.supportbot.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import ru.erdc.isup.supportbot.request.enumeration.ReporterContactStatus;

/** Контакт автора обращения и доступность адреса. */
@Schema(description = "Контакт автора обращения")
public record ReporterContactReadDto(
        @Schema(description = "Email из профиля ИСУП", nullable = true) String email,
        @Schema(description = "Состояние адреса") ReporterContactStatus status) {
}
