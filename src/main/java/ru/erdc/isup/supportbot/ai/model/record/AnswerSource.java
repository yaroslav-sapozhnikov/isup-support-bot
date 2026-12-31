package ru.erdc.isup.supportbot.ai.model.record;

import java.util.UUID;

/**
 * Ссылка генератора на фрагмент и предложенная цитата.
 * @param chunkId Идентификатор фрагмента.
 * @param quote Дословная цитата.
 */
public record AnswerSource(UUID chunkId, String quote) {
}
