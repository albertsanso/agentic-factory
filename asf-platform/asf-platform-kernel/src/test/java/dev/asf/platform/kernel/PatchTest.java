package dev.asf.platform.kernel;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PatchTest {

    private static final byte[] BYTES = {'+', (byte) 0xE9, '\n'};

    @Test
    void isEqualByContent() {
        assertEquals(Patch.of(BYTES), Patch.of(BYTES.clone()));
        assertEquals(Patch.of(BYTES).hashCode(), Patch.of(BYTES.clone()).hashCode());
        assertNotEquals(Patch.of(BYTES), Patch.of(new byte[] {'+', (byte) 0xEA, '\n'}));
    }

    @Test
    void sharesNoArray() {
        var given = BYTES.clone();
        var patch = Patch.of(given);
        given[0] = 'x';
        patch.bytes()[1] = 'x';

        assertArrayEquals(BYTES, patch.bytes());
        assertEquals(3, patch.size());
    }

    @Test
    void isBlankWhenItHoldsOnlyAsciiWhiteSpace() {
        assertTrue(Patch.of(new byte[0]).isBlank());
        assertTrue(Patch.of(" \t\r\n\f".getBytes()).isBlank());
        assertFalse(Patch.of(BYTES).isBlank());
        // A no-break space of ISO 8859-1 is content.
        assertFalse(Patch.of(new byte[] {(byte) 0xA0}).isBlank());
    }

    @Test
    void showsItsSizeAndNotItsContent() {
        assertEquals("Patch[3 bytes]", Patch.of(BYTES).toString());
    }
}
