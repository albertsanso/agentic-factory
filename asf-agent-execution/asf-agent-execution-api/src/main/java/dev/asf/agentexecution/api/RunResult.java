package dev.asf.agentexecution.api;

public sealed interface RunResult {

    /**
     * {@code risk} is null unless the agent raises the tier; workers of an older release never send it.
     * {@code report} is the report as JSON that follows the schema of the type the agent produces; it is null in
     * workers of an older release, and then the control plane makes the report from {@code output}.
     */
    record Succeeded(String summary, String output, RiskClaim risk, String report) implements RunResult {

        public Succeeded(String summary, String output, RiskClaim risk) {
            this(summary, output, risk, null);
        }

        public Succeeded(String summary, String output) {
            this(summary, output, null, null);
        }
    }

    /**
     * {@code cause} is {@code FACTORY} from a worker of an older release, which sends none. {@code question} says that
     * the agent answered that it is blocked, which is how it asks people: {@code reason} is what it needs from them.
     * It is false from a worker of a release that does not tell.
     */
    record Failed(String reason, FailureCause cause, Boolean question) implements RunResult {

        public Failed {
            cause = cause == null ? FailureCause.FACTORY : cause;
            question = question != null && question;
        }

        public Failed(String reason, FailureCause cause) {
            this(reason, cause, false);
        }

        public Failed(String reason) {
            this(reason, FailureCause.FACTORY);
        }
    }

    /** The agent did its job and the work it checked is wrong: {@code findings} says where. {@code report} as above. */
    record DefectsFound(String summary, String findings, RiskClaim risk, String report) implements RunResult {

        public DefectsFound(String summary, String findings, RiskClaim risk) {
            this(summary, findings, risk, null);
        }

        public DefectsFound(String summary, String findings) {
            this(summary, findings, null, null);
        }
    }
}
