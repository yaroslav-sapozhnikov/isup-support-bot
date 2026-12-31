package ru.erdc.isup.supportbot.ai.prompt;



import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Реестр версионированных prompt-ресурсов")
class PromptRegistryTest {

    @Test
    @DisplayName("Одинаковые ресурсы m3-v2 дают одинаковый SHA-256 набора")
    void sameResourcesProduceSameChecksum() {
        PromptRegistry first = registry("classification", "answer", "direct", "bug", "escalation");
        PromptRegistry second = registry("classification", "answer", "direct", "bug", "escalation");

        assertEquals("m3-v2", first.bundle().version());
        assertEquals(64, first.bundle().checksum().length());
        assertEquals(first.bundle().checksum(), second.bundle().checksum());
        assertEquals("classification", first.bundle().classificationPrompt());
        assertEquals("answer", first.bundle().answerPrompt());
        assertEquals("direct", first.bundle().directAnswerPrompt());
        assertEquals("bug", first.bundle().bugReportDraftPrompt());
        assertEquals("escalation", first.bundle().escalationDraftPrompt());
    }

    @Test
    @DisplayName("Изменение любого draft prompt меняет checksum набора")
    void changedDraftContentChangesChecksum() {
        PromptRegistry first = registry("classification", "answer", "direct", "bug", "escalation");
        PromptRegistry changedBug = registry("classification", "answer", "direct", "bug changed", "escalation");
        PromptRegistry changedEscalation = registry("classification", "answer", "direct", "bug", "escalation changed");

        assertNotEquals(first.bundle().checksum(), changedBug.bundle().checksum());
        assertNotEquals(first.bundle().checksum(), changedEscalation.bundle().checksum());
    }

    @Test
    @DisplayName("Пустой prompt любого типа отклоняется")
    void emptyPromptIsRejected() {
        assertThrows(IllegalStateException.class, () -> registry(" ", "answer", "direct", "bug", "escalation"));
        assertThrows(IllegalStateException.class, () -> registry("classification", "", "direct", "bug", "escalation"));
        assertThrows(IllegalStateException.class, () -> registry("classification", "answer", "", "bug", "escalation"));
        assertThrows(IllegalStateException.class, () -> registry("classification", "answer", "direct", " ", "escalation"));
        assertThrows(IllegalStateException.class, () -> registry("classification", "answer", "direct", "bug", ""));
    }

    @Test
    void promptErrorsAreReportedInRussian() {
        IllegalStateException empty = assertThrows(IllegalStateException.class,
                () -> registry(" ", "answer", "direct", "bug", "escalation"));
        IllegalStateException unnamed = assertThrows(IllegalStateException.class,
                () -> new PromptRegistry(new ByteArrayResource("text".getBytes(StandardCharsets.UTF_8)),
                        resource("answer.md", "answer"), resource("direct.md", "direct"),
                        resource("bug.md", "bug"), resource("escalation.md", "escalation")));
        Resource unreadableResource = new ByteArrayResource(new byte[0]) {
            @Override
            public java.io.InputStream getInputStream() throws IOException {
                throw new IOException("test");
            }
        };
        IllegalStateException unreadable = assertThrows(IllegalStateException.class,
                () -> new PromptRegistry(unreadableResource, resource("answer.md", "answer"),
                        resource("direct.md", "direct"), resource("bug.md", "bug"),
                        resource("escalation.md", "escalation")));

        assertEquals("Prompt-ресурс не должен быть пустым", empty.getMessage());
        assertEquals("У prompt-ресурса должно быть имя файла", unnamed.getMessage());
        assertEquals("Не удалось прочитать prompt-ресурс", unreadable.getMessage());
    }

    @Test
    @DisplayName("m3-v2 сохраняет сценарные правила и уточняет формирование searchQuery")
    void classpathPromptsAreLoaded() throws Exception {
        PromptRegistry registry = new PromptRegistry(
                new ClassPathResource("prompts/m3-v2/classification.md"),
                new ClassPathResource("prompts/m3-v2/consultation-answer.md"),
                new ClassPathResource("prompts/m3-v2/direct-answer.md"),
                new ClassPathResource("prompts/m3-v2/bug-report-draft.md"),
                new ClassPathResource("prompts/m3-v2/escalation-draft.md"));

        assertTrue(registry.bundle().classificationPrompt().contains("clarificationResult"));
        assertTrue(registry.bundle().answerPrompt().contains("chunkId"));
        assertTrue(registry.bundle().directAnswerPrompt().contains("sources=[]"));
        assertFalse(new ClassPathResource("prompts/m2-v1/classification.md").exists());
        assertFalse(new ClassPathResource("prompts/m2-v2/classification.md").exists());
        assertTrue(registry.bundle().classificationPrompt().contains("requestConfirmation"));
        assertTrue(registry.bundle().classificationPrompt().contains("Сохраняй краткую естественную формулировку"));
        assertTrue(registry.bundle().bugReportDraftPrompt().contains("`title`"));
        assertTrue(registry.bundle().bugReportDraftPrompt().contains("`description`"));
        assertTrue(registry.bundle().escalationDraftPrompt().contains("причиной передачи"));
    }

    private PromptRegistry registry(String classification, String answer, String direct, String bug, String escalation) {
        return new PromptRegistry(
                resource("classification.md", classification),
                resource("consultation-answer.md", answer),
                resource("direct-answer.md", direct),
                resource("bug-report-draft.md", bug),
                resource("escalation-draft.md", escalation));
    }

    private Resource resource(String name, String content) {
        return new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return name;
            }
        };
    }
}
