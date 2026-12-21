package dev.asf.platform.web;

import org.springframework.util.unit.DataSize;

/**
 * {@code asf.max-change-size}, which the processes that take a change from somewhere apply: execution from a sandbox,
 * the control plane from the branch of a pull request.
 */
public final class ChangeSizeLimit {

    private static final DataSize MIN = DataSize.ofKilobytes(1);
    /** A patch is held in memory several times per run, and this stays far below what a column holds. */
    private static final DataSize MAX = DataSize.ofMegabytes(100);

    private ChangeSizeLimit() {}

    /** The limit in bytes; throws if it is outside 1 KB to 100 MB. */
    public static int bytes(DataSize limit) {
        if (limit.compareTo(MIN) < 0 || limit.compareTo(MAX) > 0) {
            throw new IllegalStateException(
                    "asf.max-change-size (ASF_MAX_CHANGE_SIZE) must be between 1KB and 100MB, but is %d bytes"
                            .formatted(limit.toBytes()));
        }
        return (int) limit.toBytes();
    }
}
