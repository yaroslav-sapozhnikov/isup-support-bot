package ru.erdc.isup.supportbot.common.util;

/** Операции нормализации строк без внешних зависимостей. */
public final class StringUtils {

    private StringUtils() {
    }

    /**
     * Удаляет пробельные символы по краям и заменяет пустое значение на {@code null}.
     * @param value Исходное значение.
     * @return Нормализованное значение или {@code null}.
     */
    public static String trimToNull(String value) {
        if (isBlank(value)) {
            return null;
        }
        return value.trim();
    }

    /**
     * Проверяет отсутствие значения или наличие только пробельных символов.
     * @param value Исходное значение.
     * @return {@code true} для {@code null} и пустой после обрезки строки.
     */
    public static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
