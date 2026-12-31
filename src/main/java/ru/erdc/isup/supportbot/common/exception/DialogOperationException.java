package ru.erdc.isup.supportbot.common.exception;

import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;

/** Безопасный код конфликта reservation или позднего завершения. */
public class DialogOperationException extends RuntimeException {
    private final ErrorCode code;

    /**
     * Инициализирует ошибку безопасным прикладным кодом.
     * @param code Код ошибки.
     */
    public DialogOperationException(ErrorCode code) {
        super(code.name());
        this.code = code;
    }

    /**
     * Возвращает безопасный код ошибки.
     * @return Прикладной код ошибки.
     */
    public ErrorCode code() {
        return code;
    }
}
