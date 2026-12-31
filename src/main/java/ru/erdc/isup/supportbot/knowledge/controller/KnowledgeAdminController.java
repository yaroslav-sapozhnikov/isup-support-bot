package ru.erdc.isup.supportbot.knowledge.controller;

import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeDocumentListReadDto;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeDocumentReadDto;
import ru.erdc.isup.supportbot.knowledge.service.KnowledgeDocumentService;
import ru.erdc.isup.supportbot.security.service.CurrentUserService;

/** Admin API неизменяемых Markdown-документов. */
@RestController
@RequestMapping("/admin/knowledge/documents")
@RequiredArgsConstructor
public class KnowledgeAdminController {
    // Проверка служебных полномочий скрыта в публичной версии.
    private final KnowledgeDocumentService knowledgeService;
    private final CurrentUserService currentUserService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Загрузить документ",
            description = "Идемпотентность определяется SHA-256 Markdown; requestId не используется.")
    public KnowledgeDocumentReadDto create(@RequestParam String title, @RequestPart("file") MultipartFile file) {
        return knowledgeService.createDocument(currentUserService.getCurrentUserId(), title, file);
    }

    @PostMapping("/{documentId}/withdraw")
    @Operation(summary = "Отозвать документ",
            description = "Повторный отзыв возвращает документ с исходным withdrawnAt.")
    public KnowledgeDocumentReadDto withdraw(@PathVariable UUID documentId) {
        currentUserService.getCurrentUserId();
        return knowledgeService.withdrawDocument(documentId);
    }

    @GetMapping
    @Operation(summary = "Получить документы")
    public KnowledgeDocumentListReadDto list() {
        currentUserService.getCurrentUserId();
        return knowledgeService.listDocuments();
    }
}
