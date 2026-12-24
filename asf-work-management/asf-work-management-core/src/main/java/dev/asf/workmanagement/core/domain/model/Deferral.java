package dev.asf.workmanagement.core.domain.model;

/**
 * Why a proposal left a requirement out. {@code dependency} is the requirement that it waits for, and {@code text} what
 * the agent said for {@code GOAL}; each is null for the other reasons.
 */
public record Deferral(int requirement, Reason reason, Integer dependency, String text) {

    public enum Reason {
        /** The only one that an agent judged. */
        GOAL,
        /** It depends on a requirement that is neither finished nor in the scope. */
        DEPENDENCY,
        REVIEW_TIME,
        AGENT_BUDGET,
        /** It has no repository or no criterion yet. */
        NOT_READY,
        /** There were more requirements than an agent is asked about at once. */
        NOT_JUDGED
    }
}
