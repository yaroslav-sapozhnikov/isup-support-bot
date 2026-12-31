package ru.erdc.isup.supportbot.request.enumeration;

/** Приоритет записи; новая запись получает NORMAL. */
public enum RequestPriority {
    /** Низкий приоритет обработки. */
    LOW,
    /** Обычный приоритет обработки. */
    NORMAL,
    /** Высокий приоритет обработки. */
    HIGH
}
