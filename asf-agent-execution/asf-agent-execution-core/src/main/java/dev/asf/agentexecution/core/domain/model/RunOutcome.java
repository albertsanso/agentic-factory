package dev.asf.agentexecution.core.domain.model;

/** What a worker reports at the end. */
public sealed interface RunOutcome {

    /** {@code risk} is null unless the agent raised the tier. */
    record Succeeded(String summary, String output, RiskClaim risk) implements RunOutcome {

        public Succeeded(String summary, String output) {
            this(summary, output, null);
        }
    }

    record Failed(String reason) implements RunOutcome {}

    /** The agent did its job and the work it checked is wrong: {@code findings} says where. */
    record DefectsFound(String summary, String findings, RiskClaim risk) implements RunOutcome {

        public DefectsFound(String summary, String findings) {
            this(summary, findings, null);
        }
    }
}
