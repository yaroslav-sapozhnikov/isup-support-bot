package ru.erdc.isup.supportbot.common.exception;

import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;

/** Ошибка разрешённого Markdown с безопасным кодом для хранения и HTTP-ответа. */
public class KnowledgeValidationException extends RuntimeException {
    private final ErrorCode code;

    /**
     * Инициализирует ошибку безопасным прикладным кодом.
     * @param code Код ошибки.
     */
    public KnowledgeValidationException(ErrorCode code) {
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
