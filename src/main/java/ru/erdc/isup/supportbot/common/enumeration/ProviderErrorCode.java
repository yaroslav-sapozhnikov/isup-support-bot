package ru.erdc.isup.supportbot.common.enumeration;

/** Безопасный код ошибки AI-провайдера, сохраняемый в BOT-ответе. */
public enum ProviderErrorCode {
    /** Провайдер вернул ответ, не прошедший проверку приложения. */
    PROVIDER_INVALID_RESPONSE,
    /** Провайдер недоступен или вызов завершился транспортной ошибкой. */
    PROVIDER_UNAVAILABLE
}
