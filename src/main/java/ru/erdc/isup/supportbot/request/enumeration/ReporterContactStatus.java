package ru.erdc.isup.supportbot.request.enumeration;

/** Состояние контакта автора обращения. */
public enum ReporterContactStatus {
    /** Адрес получен из профиля. */
    AVAILABLE,
    /** Профиль получен, но адрес в нём не указан. */
    NOT_PROVIDED,
    /** Профиль или адрес получить не удалось. */
    UNAVAILABLE
}
