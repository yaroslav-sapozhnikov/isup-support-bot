package ru.erdc.isup.supportbot.request.controller.open_api;

/** Примеры запросов редактирования и подтверждения для OpenAPI. */
public final class RequestApiExamples {
    /** Пример полной ручной редакции. */
    public static final String REQUEST_UPDATE = """
            {"revision":1,"title":"Ошибка отчёта","description":"## Шаги\n1. Открыть отчёт\n\n## Фактический результат\nПустая страница"}
            """;
    /** Пример подтверждения редакции. */
    public static final String CONFIRM = """
            {"revision":1}
            """;

    private RequestApiExamples() {
    }
}
