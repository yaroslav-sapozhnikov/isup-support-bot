package ru.erdc.isup.supportbot.message.mapping;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;
import ru.erdc.isup.supportbot.message.dto.FeedbackReadDto;
import ru.erdc.isup.supportbot.message.model.Feedback;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FeedbackMapperTest {
    private final FeedbackMapper mapper = Mappers.getMapper(FeedbackMapper.class);

    @Test
    void mapsCompositeMessageIdAndTimestamps() {
        UUID messageId = UUID.fromString("30000000-0000-4000-8000-000000000001");
        Instant createdAt = Instant.parse("2026-12-30T08:00:00Z");
        Instant updatedAt = Instant.parse("2026-12-30T08:05:00Z");
        Feedback feedback = Feedback.create(messageId, "owner", 3, "До");
        feedback.update(5, "После");
        ReflectionTestUtils.setField(feedback, "createdAt", createdAt);
        ReflectionTestUtils.setField(feedback, "updatedAt", updatedAt);

        FeedbackReadDto result = mapper.toReadDto(feedback);

        assertEquals(messageId, result.messageId());
        assertEquals(5, result.rating());
        assertEquals("После", result.comment());
        assertEquals(createdAt, result.createdAt());
        assertEquals(updatedAt, result.updatedAt());
    }
}
