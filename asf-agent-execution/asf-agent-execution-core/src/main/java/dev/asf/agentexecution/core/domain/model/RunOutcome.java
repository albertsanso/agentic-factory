package dev.asf.agentexecution.core.domain.model;

/** What a worker reports at the end. */
public sealed interface RunOutcome {

    /**
     * {@code risk} is null unless the agent raised the tier. {@code report} is the JSON of the report that follows
     * the schema of the agent's type, or null if the worker sent none; storage does not keep it.
     */
    record Succeeded(String summary, String output, RiskClaim risk, String report) implements RunOutcome {

        public Succeeded(String summary, String output, RiskClaim risk) {
            this(summary, output, risk, null);
        }

        public Succeeded(String summary, String output) {
            this(summary, output, null, null);
        }
    }

    /** {@code question} says that the agent asked people in place of a result: {@code reason} is what it asked. */
    record Failed(String reason, FailureCause cause, boolean question) implements RunOutcome {

        public Failed {
            cause = cause == null ? FailureCause.FACTORY : cause;
        }

        public Failed(String reason, FailureCause cause) {
            this(reason, cause, false);
        }

        public Failed(String reason) {
            this(reason, FailureCause.FACTORY);
        }
    }

    /** The agent did its job and the work it checked is wrong: {@code findings} says where. */
    record DefectsFound(String summary, String findings, RiskClaim risk, String report) implements RunOutcome {

        public DefectsFound(String summary, String findings, RiskClaim risk) {
            this(summary, findings, risk, null);
        }

        public DefectsFound(String summary, String findings) {
            this(summary, findings, null, null);
        }
    }
}
