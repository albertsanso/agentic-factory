package dev.asf.preview.core.domain.model;

import dev.asf.platform.kernel.RunId;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * One version of a preview in a sandbox of its own. {@code removal} says that its sandbox is to be removed, and
 * {@code removed} that it was. {@code output} is the end of what the application printed when it did not start: data of
 * generated code.
 */
public record Generation(
        int number,
        PreviewVersion version,
        boolean ready,
        boolean removal,
        boolean removed,
        String output) {

    /** The sandbox follows from the preview and the number, so that a crash cannot leave one that nobody knows. */
    public static RunId sandboxOf(UUID preview, int number) {
        return new RunId(UUID.nameUUIDFromBytes((preview + "/" + number).getBytes(StandardCharsets.UTF_8)));
    }

    Generation withReady() {
        return new Generation(number, version, true, removal, removed, output);
    }

    Generation toRemove() {
        return removal ? this : new Generation(number, version, ready, true, removed, output);
    }

    Generation withRemoved() {
        return new Generation(number, version, ready, true, true, output);
    }

    Generation withOutput(String printed) {
        return new Generation(number, version, ready, removal, removed, printed);
    }
}
