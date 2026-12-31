package ru.erdc.isup.supportbot.common.exception;

import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;

/** Ошибка жизненного цикла корпуса с безопасным кодом для ProblemDetail. */
public class KnowledgeOperationException extends RuntimeException {
    private final ErrorCode code;

    /**
     * Инициализирует ошибку безопасным прикладным кодом.
     * @param code Код ошибки.
     */
    public KnowledgeOperationException(ErrorCode code) {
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
