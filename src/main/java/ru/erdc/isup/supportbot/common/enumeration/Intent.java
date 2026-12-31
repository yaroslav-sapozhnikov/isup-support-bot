package ru.erdc.isup.supportbot.common.enumeration;

/** Намерение пользователя, определённое классификатором. */
public enum Intent {
    /** Вопрос по инструкции либо работе ИСУП. */
    CONSULTATION,
    /** Сообщение о дефекте. */
    BUG_REPORT,
    /** Просьба передать вопрос специалисту. */
    ESCALATION,
    /** Неоднозначный запрос, требующий уточнения. */
    CLARIFICATION
}
