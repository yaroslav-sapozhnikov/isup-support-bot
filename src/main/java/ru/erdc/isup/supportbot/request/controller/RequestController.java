package ru.erdc.isup.supportbot.request.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ru.erdc.isup.supportbot.request.controller.open_api.RequestApiExamples;
import ru.erdc.isup.supportbot.request.dto.RequestConfirmDto;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestUpdateDto;
import ru.erdc.isup.supportbot.request.service.RequestService;
import ru.erdc.isup.supportbot.security.service.CurrentUserService;

/** Пользовательское редактирование и явное подтверждение обращений. */
@RestController
@RequiredArgsConstructor
public class RequestController {
    private final RequestService requestService;
    private final CurrentUserService currentUserService;

    @PutMapping("/requests/{id}")
    @Operation(summary = "Сохранить правки обращения")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = RequestUpdateDto.class),
            examples = @ExampleObject(value = RequestApiExamples.REQUEST_UPDATE)))
    public RequestReadDto update(@PathVariable UUID id, @Valid @RequestBody RequestUpdateDto request) {
        return requestService.update(currentUserService.getCurrentUserId(), id, request);
    }

    @PostMapping("/requests/{id}/confirm")
    @Operation(summary = "Подтвердить и зарегистрировать обращение")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = RequestConfirmDto.class),
            examples = @ExampleObject(value = RequestApiExamples.CONFIRM)))
    public RequestReadDto confirm(@PathVariable UUID id, @Valid @RequestBody RequestConfirmDto request) {
        return requestService.confirm(currentUserService.getCurrentUserId(), id, request);
    }
}
