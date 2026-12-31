package ru.erdc.isup.supportbot.message.mapping;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;
import ru.erdc.isup.supportbot.message.dto.DialogReadDto;
import ru.erdc.isup.supportbot.message.enumeration.DialogStatus;
import ru.erdc.isup.supportbot.message.model.Dialog;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DialogMapperTest {
    private final DialogMapper mapper = Mappers.getMapper(DialogMapper.class);

    @Test
    void mapsDialogIdAndLifecycleTimestamps() throws Exception {
        var constructor = Dialog.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        Dialog dialog = constructor.newInstance();
        UUID id = UUID.fromString("20000000-0000-4000-8000-000000000001");
        Instant startedAt = Instant.parse("2026-12-01T08:00:00Z");
        Instant lastActivityAt = Instant.parse("2026-12-02T09:00:00Z");
        Instant closedAt = Instant.parse("2026-12-03T10:00:00Z");
        ReflectionTestUtils.setField(dialog, "id", id);
        ReflectionTestUtils.setField(dialog, "title", "Вопрос");
        ReflectionTestUtils.setField(dialog, "status", DialogStatus.CLOSED);
        ReflectionTestUtils.setField(dialog, "startedAt", startedAt);
        ReflectionTestUtils.setField(dialog, "lastActivityAt", lastActivityAt);
        ReflectionTestUtils.setField(dialog, "closedAt", closedAt);

        DialogReadDto result = mapper.toReadDto(dialog);

        assertEquals(id, result.dialogId());
        assertEquals("Вопрос", result.title());
        assertEquals(DialogStatus.CLOSED, result.status());
        assertEquals(startedAt, result.startedAt());
        assertEquals(lastActivityAt, result.lastActivityAt());
        assertEquals(closedAt, result.closedAt());
    }
}
