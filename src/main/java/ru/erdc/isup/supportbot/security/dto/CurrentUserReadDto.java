package ru.erdc.isup.supportbot.security.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Идентификатор текущего пользователя, извлечённый из JWT.
 */
@Schema(description = "DTO текущего пользователя")
public record CurrentUserReadDto(
        @Schema(description = "Идентификатор пользователя в Keycloak",
        example = "00000000-0000-4000-8000-000000000001")
        String userId) {
}
