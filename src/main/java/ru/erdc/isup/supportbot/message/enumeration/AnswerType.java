package ru.erdc.isup.supportbot.message.enumeration;

/** Тип BOT-ответа, сохранённого в истории. */
public enum AnswerType {
    /** Ответ языковой модели. */
    AI,
    /** Обоснованный отказ в ответе. */
    REFUSAL,
    /** Сохранённая ошибка провайдера. */
    ERROR
}
