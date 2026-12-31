package ru.erdc.isup.supportbot.request.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.request.controller.open_api.RequestAdminApiExamples;
import ru.erdc.isup.supportbot.request.dto.AdminRequestDetailsReadDto;
import ru.erdc.isup.supportbot.request.dto.AdminRequestListReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestStatusUpdateDto;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;
import ru.erdc.isup.supportbot.request.service.AdminRequestService;

/** API специалиста для работы с подтверждёнными обращениями. */
@RestController
@RequiredArgsConstructor
public class RequestAdminController {
    // Проверка служебных полномочий скрыта в публичной версии.
    private final AdminRequestService adminRequestService;

    @GetMapping("/admin/requests")
    @Operation(summary = "Получить подтверждённые обращения",
            description = "FORMING не возвращаются.")
    public AdminRequestListReadDto list(@RequestParam(required = false) RequestType type,
                                        @RequestParam(required = false) RequestStatus status) {
        return adminRequestService.list(type, status);
    }

    @GetMapping("/admin/requests/{id}")
    @Operation(summary = "Прочитать подтверждённую запись и полную переписку")
    public AdminRequestDetailsReadDto read(@PathVariable UUID id) {
        return adminRequestService.read(id);
    }

    @PatchMapping("/admin/requests/{id}/status")
    @Operation(summary = "Изменить рабочий статус без автоматической отправки письма")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = RequestStatusUpdateDto.class),
            examples = @ExampleObject(value = RequestAdminApiExamples.STATUS_UPDATE)))
    public RequestReadDto changeStatus(@PathVariable UUID id, @Valid @RequestBody RequestStatusUpdateDto request) {
        return adminRequestService.changeStatus(id, request.status());
    }
}
