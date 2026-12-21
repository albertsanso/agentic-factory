package dev.asf.execution.adapter.docker;

import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProcessesTest {

    @Test
    void keepsShortOutput() throws Exception {
        assertEquals("0123456789", capture("0123456789", 10).text());
        assertFalse(capture("0123456789", 10).truncated());
        assertEquals("", capture("", 10).text());
    }

    @Test
    void cutsTheMiddleOutOfLongOutput() throws Exception {
        var captured = capture("0123456789abcdef", 10);

        assertEquals("01234\n[... 6 bytes omitted ...]\nbcdef", captured.text());
        assertTrue(captured.truncated());
    }

    @Test
    void givesBackTheBytesThatWentIn() {
        // Not UTF-8, and longer than half of the limit, so that head and tail are joined.
        var bytes = new byte[] {(byte) 0xE9, 0, (byte) 0xFF, '\n', (byte) 0x85, 'a', 'b'};

        var output = Processes.run(List.of("cat"), Map.of(), bytes, Duration.ofSeconds(30), bytes.length);

        assertArrayEquals(bytes, output.out().bytes());
        assertFalse(output.out().truncated());
    }

    @Test
    void flagsOutputOneByteOverTheLimit() {
        var output = Processes.run(List.of("cat"), Map.of(), new byte[11], Duration.ofSeconds(30), 10);

        assertTrue(output.out().truncated());
        assertTrue(output.truncated());
    }

    private static Processes.Captured capture(String text, int max) throws Exception {
        return Processes.capture(new ByteArrayInputStream(text.getBytes()), max);
    }
}
