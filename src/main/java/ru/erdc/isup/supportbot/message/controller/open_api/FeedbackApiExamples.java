package ru.erdc.isup.supportbot.message.controller.open_api;

/** Пример создания или изменения оценки. */
public final class FeedbackApiExamples {
    /** Пример тела запроса создания или изменения оценки. */
    public static final String UPDATE = """
            {"rating":5,"comment":"Ответ помог решить вопрос"}
            """;

    /** Запрещает создание класса констант. */
    private FeedbackApiExamples() {
    }
}
