package dev.asf.execution.adapter.docker;

import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ProcessesTest {

    @Test
    void keepsShortOutput() throws Exception {
        assertEquals(new Processes.Captured("0123456789", false), capture("0123456789", 10));
        assertEquals(new Processes.Captured("", false), capture("", 10));
    }

    @Test
    void cutsTheMiddleOutOfLongOutput() throws Exception {
        assertEquals(
                new Processes.Captured("01234\n[... 6 bytes omitted ...]\nbcdef", true), capture("0123456789abcdef", 10));
    }

    private static Processes.Captured capture(String text, int max) throws Exception {
        return Processes.capture(new ByteArrayInputStream(text.getBytes()), max);
    }
}
