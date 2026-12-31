package ru.erdc.isup.supportbot.knowledge.controller;

import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeChunkReadDto;
import ru.erdc.isup.supportbot.knowledge.service.KnowledgeDocumentService;
import ru.erdc.isup.supportbot.security.service.CurrentUserService;

/** Чтение исходного фрагмента ответа. */
@RestController
@RequiredArgsConstructor
public class KnowledgeChunkController {
    // Проверка служебных полномочий скрыта в публичной версии.
    private final KnowledgeDocumentService knowledgeService;
    private final CurrentUserService currentUserService;

    @GetMapping("/knowledge/chunks/{chunkId}")
    @Operation(summary = "Прочитать проверяемый фрагмент",
            description = "PREPARING, FAILED и несуществующие фрагменты возвращают одинаковый 404.")
    public KnowledgeChunkReadDto read(@PathVariable UUID chunkId) {
        currentUserService.getCurrentUserId();
        return knowledgeService.readChunk(chunkId);
    }
}
