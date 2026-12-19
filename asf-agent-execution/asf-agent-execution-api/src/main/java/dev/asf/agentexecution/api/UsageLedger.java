package dev.asf.agentexecution.api;

/** Used by the LLM gateway to report what each model call used. */
public interface UsageLedger {

    /** Reporting a call again has no effect. Returns false if there is no such run. */
    boolean record(ModelCallUsage call);
}
