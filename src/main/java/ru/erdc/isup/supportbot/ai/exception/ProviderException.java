package ru.erdc.isup.supportbot.ai.exception;

import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;

/** Безопасная ошибка провайдера с кодом и необязательной диагностикой. */
public class ProviderException extends RuntimeException {
    private final ProviderErrorCode errorCode;

    public ProviderException(ProviderErrorCode errorCode) {
        this(errorCode, null);
    }

    public ProviderException(ProviderErrorCode errorCode, String diagnostic) {
        super(diagnostic == null ? errorCode.name() : errorCode.name() + ":" + diagnostic);
        this.errorCode = errorCode;
    }

    /** Создаёт ошибку структуры или содержимого ответа без дополнительной диагностики. */
    public static ProviderException invalidResponse() {
        return new ProviderException(ProviderErrorCode.PROVIDER_INVALID_RESPONSE);
    }

    /** Создаёт ошибку ответа с кратким описанием нарушенного правила. */
    public static ProviderException invalidResponse(String diagnostic) {
        return new ProviderException(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, diagnostic);
    }

    public ProviderErrorCode errorCode() {
        return errorCode;
    }
}
