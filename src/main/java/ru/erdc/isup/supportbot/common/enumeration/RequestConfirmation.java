package ru.erdc.isup.supportbot.common.enumeration;

/** Ответ пользователя на предложение создать обращение. */
public enum RequestConfirmation {
    /** Пользователь согласился создать черновик. */
    CONFIRMED,
    /** Пользователь отклонил создание черновика. */
    REJECTED,
    /** Ответ не позволяет определить решение. */
    UNCLEAR,
    /** Ответ не относится к ожиданию согласия. */
    NOT_APPLICABLE
}
