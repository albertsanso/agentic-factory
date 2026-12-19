package dev.asf.agentexecution.api;

/**
 * Used by the tool gateway: each tool call is admitted before it runs and reported when it has ended. The
 * ledger counts the calls of an attempt, remembers them by the ID that the model gave them, and records them
 * without their content.
 */
public interface ToolCallLedger {

    /** Throws if the call cannot be recorded, also for an unknown run; then it must not run. */
    ToolCallAnswer admit(ToolCallRequest request);

    /** Reporting a call again has no effect. Throws if it cannot be recorded. */
    void finish(ToolCallReport report);
}
