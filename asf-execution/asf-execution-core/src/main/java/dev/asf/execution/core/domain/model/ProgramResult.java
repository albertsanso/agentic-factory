package dev.asf.execution.core.domain.model;

import java.util.List;

/** {@code egress} holds the requests that left the sandbox since the last result; the container tool leaves it empty. */
public record ProgramResult(
        int exitCode, String stdout, String stderr, boolean truncated, boolean timedOut, List<EgressRecord> egress) {

    public ProgramResult(int exitCode, String stdout, String stderr, boolean truncated, boolean timedOut) {
        this(exitCode, stdout, stderr, truncated, timedOut, List.of());
    }
}
