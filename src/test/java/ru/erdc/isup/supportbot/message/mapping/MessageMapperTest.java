package ru.erdc.isup.supportbot.message.mapping;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeChunk;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;
import ru.erdc.isup.supportbot.message.dto.FeedbackReadDto;
import ru.erdc.isup.supportbot.message.dto.MessageReadDto;
import ru.erdc.isup.supportbot.message.dto.MessageSourceReadDto;
import ru.erdc.isup.supportbot.message.enumeration.AnswerType;
import ru.erdc.isup.supportbot.message.model.Message;
import ru.erdc.isup.supportbot.message.model.MessageSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MessageMapperTest {
    private final MessageMapper mapper = Mappers.getMapper(MessageMapper.class);

    @Test
    void mapsUserWithEmptyOptionalValues() {
        Message user = Message.user(UUID.randomUUID(), "Вопрос", Instant.parse("2026-12-01T08:00:00Z"));

        MessageReadDto result = mapper.toReadDto(user, List.of(), null);

        assertEquals(user.getId(), result.id());
        assertEquals("Вопрос", result.text());
        assertEquals(List.of(), result.sources());
        assertNull(result.feedback());
        assertNull(result.answerType());
        assertNull(result.action());
    }

    @Test
    void mapsBotMetadataSourcesAndFeedback() {
        Message bot = Message.bot(UUID.randomUUID(), UUID.randomUUID(), "Ответ",
                Instant.parse("2026-12-01T08:01:00Z"), AnswerType.AI, Intent.CONSULTATION,
                BigDecimal.ONE, Action.ANSWER, "Stub", "m3-v1", "0".repeat(64), List.of(), null, null);
        MessageSourceReadDto source = new MessageSourceReadDto(UUID.randomUUID(), 1, BigDecimal.ONE,
                "Цитата", UUID.randomUUID(), "Документ", "Раздел");
        FeedbackReadDto feedback = new FeedbackReadDto(bot.getId(), 5, "Полезно",
                Instant.parse("2026-12-01T08:02:00Z"), Instant.parse("2026-12-01T08:03:00Z"));

        MessageReadDto result = mapper.toReadDto(bot, List.of(source), feedback);

        assertEquals(AnswerType.AI, result.answerType());
        assertEquals(Action.ANSWER, result.action());
        assertEquals("m3-v1", result.promptBundleVersion());
        assertEquals(List.of(source), result.sources());
        assertEquals(feedback, result.feedback());
    }

    @Test
    void mapsSourceWithDocumentAndChunkMetadata() {
        UUID messageId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        MessageSource source = new MessageSource(messageId, chunkId, 2, new BigDecimal("0.812300"), "Цитата");
        KnowledgeDocument document = new KnowledgeDocument(UUID.randomUUID(), "Документ", "# Документ",
                "0".repeat(64), EmbeddingProvider.CLOUD_RU, "model", 1024, "owner",
                Instant.parse("2026-12-01T08:00:00Z"));
        KnowledgeChunk chunk = new KnowledgeChunk(chunkId, document.getId(), 4, "Раздел", "Содержимое",
                "Содержимое", 2, Instant.parse("2026-12-01T08:00:00Z"));

        MessageSourceReadDto result = mapper.toReadDto(source, document, chunk);

        assertEquals(chunkId, result.chunkId());
        assertEquals(2, result.rank());
        assertEquals(new BigDecimal("0.812300"), result.similarity());
        assertEquals("Цитата", result.quote());
        assertEquals(document.getId(), result.documentId());
        assertEquals("Документ", result.documentTitle());
        assertEquals("Раздел", result.sectionTitle());
    }
}
