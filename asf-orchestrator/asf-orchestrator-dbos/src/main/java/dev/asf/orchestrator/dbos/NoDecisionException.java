package dev.asf.orchestrator.dbos;

/**
 * Governance could not say what the policy requires for a change. Public and with a message only, as DBOS stores it as
 * the result of the step and reads it back on recovery.
 */
public class NoDecisionException extends RuntimeException {

    public NoDecisionException(String message) {
        super(message);
    }
}
