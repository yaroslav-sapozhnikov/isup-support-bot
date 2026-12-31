package ru.erdc.isup.supportbot.message.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ru.erdc.isup.supportbot.message.controller.open_api.FeedbackApiExamples;
import ru.erdc.isup.supportbot.message.dto.FeedbackReadDto;
import ru.erdc.isup.supportbot.message.dto.FeedbackUpdateDto;
import ru.erdc.isup.supportbot.message.service.FeedbackService;
import ru.erdc.isup.supportbot.security.service.CurrentUserService;

/** API оценки конкретного BOT-ответа владельцем диалога. */
@RestController
@RequiredArgsConstructor
public class FeedbackController {
    private final FeedbackService feedbackService;
    private final CurrentUserService currentUserService;

    @PutMapping("/messages/{messageId}/feedback")
    @Operation(summary = "Создать или изменить оценку BOT-ответа")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = FeedbackUpdateDto.class),
            examples = @ExampleObject(value = FeedbackApiExamples.UPDATE)))
    public FeedbackReadDto put(@PathVariable UUID messageId, @Valid @RequestBody FeedbackUpdateDto request) {
        return feedbackService.put(currentUserService.getCurrentUserId(), messageId, request);
    }
}
