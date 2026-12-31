package ru.erdc.isup.supportbot.message.model.record;

import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.message.dto.MessagePairReadDto;

/** Сохранённая пара USER → BOT и безопасный код ошибки провайдера. */
public record SavedMessagePair(MessagePairReadDto completedPair, ProviderErrorCode errorCode) {
}
