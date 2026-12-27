package dev.asf.execution.adapter.process;

import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.asf.execution.core.SandboxFailure;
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

    private static final String MARKER = "asf-end-1234";

    @Test
    void findsAMarkerThatArrivesInTwoPieces() {
        // The pause makes two reads of it.
        var output = marked("printf 'out\\nasf-en'; printf 'err\\nasf' >&2; sleep 0.3; "
                + "printf 'd-1234 7 42\\n'; printf -- '-end-1234\\n' >&2", 100);

        assertEquals("7 42", output.end().orElseThrow());
        assertEquals("out", output.out().text());
        assertEquals("err", output.err().text());
    }

    @Test
    void keepsNoMoreThanTheLimitBeforeAMarker() {
        var output = marked("printf '0123456789abcdef\\nasf-end-1234 0\\n'; printf '\\nasf-end-1234\\n' >&2", 10);

        assertEquals("01234\n[... 6 bytes omitted ...]\nbcdef", output.out().text());
        assertEquals("0", output.end().orElseThrow());
    }

    @Test
    void outputThatEndsWithoutAMarkerIsNoResult() {
        var output = marked("printf 'partial'; exit 1", 100);

        assertTrue(output.end().isEmpty());
        assertEquals(1, output.exitCode());
        assertEquals("partial", output.out().text());
    }

    @Test
    void aMarkerOnOneOutputIsNotEnough() {
        var output = marked("printf '\\nasf-end-1234 0\\n'; printf 'oops' >&2", 100);

        assertTrue(output.end().isEmpty());
        assertEquals("oops", output.err().text());
    }

    @Test
    void doesNotWaitForAProcessThatKeepsTheOutputOpen() {
        var start = System.nanoTime();

        var output = marked("printf '\\nasf-end-1234 0\\n'; printf '\\nasf-end-1234\\n' >&2; sleep 20", 100);

        assertEquals("0", output.end().orElseThrow());
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 10);
    }

    @Test
    void takesALineLikeTheMarkerForOutput() {
        var output = marked("printf 'asf-end-12 9\\n\\nasf-end-1235 9\\nasf-end-1234 0\\n'; "
                + "printf '\\nasf-end-1234\\n' >&2", 100);

        assertEquals("asf-end-12 9\n\nasf-end-1235 9", output.out().text());
        assertEquals("0", output.end().orElseThrow());
    }

    @Test
    void givesUpWhenNothingArrivesInTime() {
        var failure = assertThrows(
                SandboxFailure.class,
                () -> Processes.runToMarker(
                        List.of("sleep", "20"), Map.of(), null, MARKER, Duration.ofSeconds(1), 100));

        assertEquals(SandboxFailure.Reason.UNAVAILABLE, failure.reason());
    }

    private static Processes.Marked marked(String script, int max) {
        return Processes.runToMarker(
                List.of("sh", "-c", script), Map.of(), null, MARKER, Duration.ofSeconds(30), max);
    }
}
