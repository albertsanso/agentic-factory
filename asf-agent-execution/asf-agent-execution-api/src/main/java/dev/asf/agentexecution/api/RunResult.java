package dev.asf.agentexecution.api;

public sealed interface RunResult {

    /** {@code risk} is null unless the agent raises the tier; workers of an older release never send it. */
    record Succeeded(String summary, String output, RiskClaim risk) implements RunResult {

        public Succeeded(String summary, String output) {
            this(summary, output, null);
        }
    }

    record Failed(String reason) implements RunResult {}

    /** The agent did its job and the work it checked is wrong: {@code findings} says where. */
    record DefectsFound(String summary, String findings, RiskClaim risk) implements RunResult {

        public DefectsFound(String summary, String findings) {
            this(summary, findings, null);
        }
    }
}
