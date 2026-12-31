package ru.erdc.isup.supportbot.security.controller;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.erdc.isup.supportbot.security.dto.CurrentUserReadDto;
import ru.erdc.isup.supportbot.security.service.CurrentUserService;

/** API идентичности текущего пользователя. */
@RestController
@RequiredArgsConstructor
public class CurrentUserController {
    private final CurrentUserService currentUserService;

    @GetMapping("/me")
    @Operation(summary = "Получить ID текущего пользователя")
    public CurrentUserReadDto me() {
        return new CurrentUserReadDto(currentUserService.getCurrentUserId());
    }
}
