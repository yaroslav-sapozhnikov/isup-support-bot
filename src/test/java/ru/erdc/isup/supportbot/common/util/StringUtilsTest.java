package ru.erdc.isup.supportbot.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StringUtilsTest {

    @Test
    void trimToNullNormalizesMissingAndBlankValues() {
        assertNull(StringUtils.trimToNull(null));
        assertNull(StringUtils.trimToNull(""));
        assertNull(StringUtils.trimToNull(" \t\n"));
        assertNull(StringUtils.trimToNull("\u2003"));
    }

    @Test
    void trimToNullTrimsPresentValue() {
        assertEquals("текст", StringUtils.trimToNull("  текст\n"));
    }

    @Test
    void isBlankHandlesNullAndUnicodeWhitespace() {
        assertTrue(StringUtils.isBlank(null));
        assertTrue(StringUtils.isBlank(" \t\n"));
        assertTrue(StringUtils.isBlank("\u2003"));
        assertFalse(StringUtils.isBlank(" текст "));
    }
}
