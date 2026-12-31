package ru.erdc.isup.supportbot.common.enumeration;

/** Результат обработки ответа на предыдущий уточняющий вопрос. */
public enum ClarificationResult {
    /** Уточнение получило достаточные сведения. */
    RESOLVED,
    /** Уточнение не дало недостающих сведений. */
    FAILED,
    /** Ответ не относится к ожидаемому уточнению. */
    NOT_APPLICABLE
}
