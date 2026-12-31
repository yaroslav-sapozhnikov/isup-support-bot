package ru.erdc.isup.supportbot.message.enumeration;

/** Доступность диалога для новых сообщений. */
public enum DialogStatus {
    /** Диалог принимает новые сообщения. */
    ACTIVE,
    /** Диалог доступен только для чтения и повторов сохранённых исходов. */
    CLOSED
}
