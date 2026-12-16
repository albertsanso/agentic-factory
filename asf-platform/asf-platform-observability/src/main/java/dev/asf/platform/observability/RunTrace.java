package dev.asf.platform.observability;

import dev.asf.platform.kernel.RunId;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The trace of one run. Its IDs are derived from the run ID, so every process that knows the run can add to its
 * trace, and name the parent of its spans before that parent is written, without receiving context from anyone.
 */
public final class RunTrace {

    private RunTrace() {}

    /** The 128 bits of the run ID. */
    public static String traceId(RunId run) {
        var id = run.value();
        return HexFormat.of().toHexDigits(id.getMostSignificantBits())
                + HexFormat.of().toHexDigits(id.getLeastSignificantBits());
    }

    public static String runSpanId(RunId run) {
        return spanId("run " + run.value());
    }

    public static String attemptSpanId(RunId run, int attempt) {
        return spanId("attempt " + run.value() + " " + attempt);
    }

    private static String spanId(String of) {
        try {
            var hash = ByteBuffer.wrap(
                    MessageDigest.getInstance("SHA-256").digest(of.getBytes(StandardCharsets.UTF_8)));
            var id = hash.getLong();
            // An ID of only zeros means "no span".
            return HexFormat.of().toHexDigits(id == 0 ? 1 : id);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java platform has SHA-256", e);
        }
    }
}
