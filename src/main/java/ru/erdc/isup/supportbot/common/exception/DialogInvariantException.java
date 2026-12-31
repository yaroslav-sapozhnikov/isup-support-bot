package ru.erdc.isup.supportbot.common.exception;

/** Ошибка нарушения сохранённых связей диалога. */
public class DialogInvariantException extends RuntimeException {

    /** Создаёт ошибку с внутренней диагностикой нарушенного инварианта. */
    public DialogInvariantException(String message) {
        super(message);
    }
}
