package ru.erdc.isup.supportbot.knowledge.service;



import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.exception.KnowledgeValidationException;
import ru.erdc.isup.supportbot.knowledge.model.record.PreparedChunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Токенное разбиение Markdown")
class MarkdownChunkerTest {
    private final ScriptedAiProvider provider = new ScriptedAiProvider();
    private final MarkdownChunker chunker = new MarkdownChunker();

    @AfterEach
    void resetProvider() {
        provider.reset();
    }

    @Test
    @DisplayName("Разделы получают иерархию заголовков, а Markdown-атомы сохраняются")
    void sectionsKeepHierarchyAndMarkdownAtoms() {
        String markdown = """
                # Отчёты
                Вводный абзац.

                ## Ежемесячный
                Первый абзац.

                - пункт один
                - пункт два

                ```sql
                SELECT 1;
                ```

                # Доступ
                Текст доступа.
                """;
        List<PreparedChunk> chunks = chunker.chunk(markdown, provider, Duration.ofSeconds(1));

        assertEquals(3, chunks.size());
        assertEquals("Отчёты", chunks.get(0).sectionTitle());
        assertEquals("Отчёты → Ежемесячный", chunks.get(1).sectionTitle());
        assertEquals("Доступ", chunks.get(2).sectionTitle());
        assertTrue(chunks.get(1).content().contains("- пункт один\n- пункт два"));
        assertTrue(chunks.get(1).content().contains("```sql\nSELECT 1;\n```"));
        assertFalse(chunks.get(1).content().contains("## Ежемесячный"));
        for (int index = 0; index < chunks.size(); index++) {
            PreparedChunk chunk = chunks.get(index);
            assertEquals(index, chunk.chunkIndex());
            assertEquals(chunk.sectionTitle() + "\n\n" + chunk.content(), chunk.embeddingText());
            assertEquals(chunk.embeddingText().codePointCount(0, chunk.embeddingText().length()), chunk.tokenCount());
        }
    }

    @Test
    @DisplayName("Целевой размер использует оценку только для набора, overlap состоит из целых абзацев")
    void packingUsesWholeAtomOverlap() {
        List<String> paragraphs = new ArrayList<>();
        for (int index = 0; index < 20; index++) {
            paragraphs.add(("Абзац " + index + " " + "я".repeat(100)));
        }
        String markdown = "# Раздел\n\n" + String.join("\n\n", paragraphs);

        List<PreparedChunk> chunks = chunker.chunk(markdown, provider, Duration.ofSeconds(1));

        assertTrue(chunks.size() >= 2);
        assertTrue(chunks.get(1).content().startsWith("Абзац "));
        String firstChunkLastParagraph = List.of(chunks.getFirst().content().split("\n\n")).getLast();
        assertTrue(chunks.get(1).content().contains(firstChunkLastParagraph));
        for (PreparedChunk chunk : chunks) {
            assertTrue(chunk.tokenCount() <= 500);
            assertFalse(chunk.content().isBlank());
        }
    }

    @Test
    @DisplayName("Длинный атом делится без потери текста и разрыва Unicode surrogate pairs")
    void oversizedAtomIsSplitWithoutLossOrBrokenUnicode() {
        String content = "😀".repeat(600);

        List<PreparedChunk> chunks = chunker.chunk("# Раздел\n\n" + content,
                provider, Duration.ofSeconds(1));

        assertTrue(chunks.size() >= 2);
        assertEquals(content, String.join("", chunks.stream().map(PreparedChunk::content).toList()));
        for (PreparedChunk chunk : chunks) {
            assertTrue(chunk.tokenCount() <= 500);
            assertValidSurrogates(chunk.content());
        }
    }

    @Test
    @DisplayName("Заголовок с разделителем свыше 500 токенов даёт SECTION_TITLE_TOO_LONG")
    void oversizedSectionTitleIsRejected() {
        String markdown = "# " + "я".repeat(600) + "\n\nТекст";

        KnowledgeValidationException exception = assertThrows(KnowledgeValidationException.class,
                () -> chunker.chunk(markdown, provider, Duration.ofSeconds(1)));

        assertEquals("SECTION_TITLE_TOO_LONG", exception.code().name());
    }

    @Test
    @DisplayName("Пустые разделы не создают чанки")
    void emptySectionsProduceNoChunks() {
        List<PreparedChunk> chunks = chunker.chunk("# Первый\n\nТекст первого\n\n## Пустой\n\n# Второй\n\nТекст",
                provider, Duration.ofSeconds(1));

        assertEquals(2, chunks.size());
        assertEquals("Первый", chunks.get(0).sectionTitle());
        assertEquals("Второй", chunks.get(1).sectionTitle());
    }

    @Test
    @DisplayName("Более 1000 чанков отклоняется")
    void moreThanThousandChunksIsRejected() {
        StringBuilder markdown = new StringBuilder();
        for (int index = 0; index < 1001; index++) {
            markdown.append("# Раздел ").append(index).append("\n\nТекст\n\n");
        }

        KnowledgeValidationException exception = assertThrows(KnowledgeValidationException.class,
                () -> chunker.chunk(markdown.toString(), provider, Duration.ofSeconds(1)));

        assertEquals("TOO_MANY_CHUNKS", exception.code().name());
    }

    @Test
    @DisplayName("Документ без ATX-заголовка или содержимого отклоняется")
    void documentRequiresAtxHeadingAndContent() {
        assertThrows(KnowledgeValidationException.class,
                () -> chunker.chunk("Текст без заголовка", provider, Duration.ofSeconds(1)));
        assertThrows(KnowledgeValidationException.class,
                () -> chunker.chunk("# Только заголовок", provider, Duration.ofSeconds(1)));
    }

    private void assertValidSurrogates(String text) {
        for (int index = 0; index < text.length(); index++) {
            char current = text.charAt(index);
            if (Character.isHighSurrogate(current)) {
                assertTrue(index + 1 < text.length() && Character.isLowSurrogate(text.charAt(index + 1)));
                index++;
            } else {
                assertFalse(Character.isLowSurrogate(current));
            }
        }
    }
}
