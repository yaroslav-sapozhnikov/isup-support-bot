package ru.erdc.isup.supportbot.message.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ru.erdc.isup.supportbot.message.dto.DialogCreateDto;
import ru.erdc.isup.supportbot.message.dto.DialogDetailsReadDto;
import ru.erdc.isup.supportbot.message.dto.DialogListReadDto;
import ru.erdc.isup.supportbot.message.dto.DialogReadDto;
import ru.erdc.isup.supportbot.message.dto.MessageCreateDto;
import ru.erdc.isup.supportbot.message.dto.MessagePairReadDto;
import ru.erdc.isup.supportbot.message.service.DialogService;
import ru.erdc.isup.supportbot.security.service.CurrentUserService;

/** API создания, чтения, продолжения и закрытия диалогов. */
@RestController
@RequiredArgsConstructor
public class DialogController {
    private final DialogService dialogService;
    private final CurrentUserService currentUserService;

    @PostMapping("/dialogs")
    @Operation(summary = "Создать диалог с первым сообщением",
            description = "Точный повтор requestId возвращает исходную пару USER → BOT.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = DialogCreateDto.class),
            examples = @ExampleObject(value = """
                    {"requestId":"10000000-0000-4000-8000-000000000001","text":"Как заполнить отчёт?"}
                    """)))
    public MessagePairReadDto create(@Valid @RequestBody DialogCreateDto request) {
        return dialogService.createDialog(currentUserService.getCurrentUserId(), request.requestId(), request.text());
    }

    @GetMapping("/dialogs")
    @Operation(summary = "Получить свои диалоги")
    public DialogListReadDto list() {
        return dialogService.listDialogs(currentUserService.getCurrentUserId());
    }

    @GetMapping("/dialogs/{dialogId}")
    @Operation(summary = "Прочитать свой диалог")
    public DialogDetailsReadDto read(@PathVariable UUID dialogId) {
        return dialogService.readDialog(currentUserService.getCurrentUserId(), dialogId);
    }

    @PostMapping("/dialogs/{dialogId}/messages")
    @Operation(summary = "Отправить сообщение в выбранный диалог",
            description = "Новое сообщение принимается после завершения предыдущей пары USER → BOT.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
            mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = MessageCreateDto.class),
            examples = @ExampleObject(value = """
                    {"text":"Уточните порядок действий"}
                    """)))
    public MessagePairReadDto send(@PathVariable UUID dialogId, @Valid @RequestBody MessageCreateDto request) {
        return dialogService.sendMessage(currentUserService.getCurrentUserId(), dialogId, request.text());
    }

    @PostMapping("/dialogs/{dialogId}/close")
    @Operation(summary = "Завершить выбранный диалог",
            description = "Повторное закрытие сохраняет первоначальное closedAt.")
    public DialogReadDto close(@PathVariable UUID dialogId) {
        return dialogService.closeDialog(currentUserService.getCurrentUserId(), dialogId);
    }
}
