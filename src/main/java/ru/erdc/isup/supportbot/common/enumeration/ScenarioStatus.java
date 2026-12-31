package ru.erdc.isup.supportbot.common.enumeration;

/** Вычисляемое состояние многошагового сценария диалога. */
public enum ScenarioStatus {
    /** Нет незавершённого уточнения или согласования обращения. */
    IDLE,
    /** Ожидается ответ на уточняющий вопрос. */
    AWAITING_CLARIFICATION,
    /** Ожидается текстовое согласие на создание обращения. */
    AWAITING_REQUEST_CONFIRMATION
}
