package dev.asf.agentexecution.api;

/** Used by the tool gateway: what a run is given about its repository is recorded before the run gets it. */
public interface ContextPackLedger {

    /**
     * Records the pack of one attempt. Only the first report of an attempt counts. Returns false if the claim has
     * ended; throws if the report cannot be recorded. Either way the pack must then not be handed out.
     */
    boolean record(ContextPackReport report);
}
