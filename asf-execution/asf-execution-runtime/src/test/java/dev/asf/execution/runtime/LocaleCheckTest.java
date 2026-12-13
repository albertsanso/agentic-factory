package dev.asf.execution.runtime;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocaleCheckTest {

    @Test
    void acceptsUtf8() {
        assertDoesNotThrow(() -> LocaleCheck.requireUtf8("UTF-8"));
    }

    @Test
    void refusesAnEncodingThatWouldChangeText() {
        var error = assertThrows(IllegalStateException.class, () -> LocaleCheck.requireUtf8("ANSI_X3.4-1968"));

        assertTrue(error.getMessage().contains("LANG=C.UTF-8"), error.getMessage());
    }
}
