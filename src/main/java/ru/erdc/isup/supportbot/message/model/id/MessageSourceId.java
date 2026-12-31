package ru.erdc.isup.supportbot.message.model.id;

import java.io.Serializable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/** Составной идентификатор источника конкретного BOT-ответа. */
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class MessageSourceId implements Serializable {
    /** Идентификатор BOT-ответа. */
    private UUID messageId;
    /** Идентификатор фрагмента базы знаний. */
    private UUID chunkId;
}
