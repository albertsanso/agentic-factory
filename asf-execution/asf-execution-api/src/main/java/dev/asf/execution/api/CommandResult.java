package dev.asf.execution.api;

import java.util.List;

/** {@code egress} holds the requests that left the sandbox through its proxy since the previous result. */
public record CommandResult(
        int exitCode, String stdout, String stderr, boolean truncated, boolean timedOut, List<EgressRequest> egress) {

    public CommandResult {
        egress = egress == null ? List.of() : List.copyOf(egress);
    }
}
