package ru.erdc.isup.supportbot.common.enumeration;

/** Безопасная причина отказа в содержательном ответе. */
public enum RefusalReason {
    /** Нет активной версии совместимой базы знаний. */
    NO_ACTIVE_KNOWLEDGE,
    /** Найденные фрагменты не прошли порог сходства. */
    LOW_SIMILARITY,
    /** Модель не нашла подтверждения ответа в контексте. */
    MODEL_NO_SUPPORT,
    /** Источники ответа не прошли проверку приложения. */
    SOURCE_VALIDATION_FAILED,
    /** Вопрос выходит за предметную область бота. */
    OUT_OF_SCOPE,
    /** Вход превышает установленный лимит символов. */
    PROMPT_LIMIT_EXCEEDED
}
