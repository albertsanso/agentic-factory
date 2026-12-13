package dev.asf.execution.api;

import dev.asf.platform.kernel.RunId;

/** One sandbox per attempt, so an attempt never sees what an earlier, abandoned one left behind. */
public record SandboxId(RunId runId, int attempt) {

    @Override
    public String toString() {
        return "asf-" + runId + "-" + attempt;
    }
}
