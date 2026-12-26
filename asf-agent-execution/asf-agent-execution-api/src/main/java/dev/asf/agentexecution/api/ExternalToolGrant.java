package dev.asf.agentexecution.api;

/**
 * An external tool of the agent version of a run, by its joined name: either the digest of the definition that is
 * offered, or why the tool is withheld from the run. The other one is null.
 */
public record ExternalToolGrant(String name, String digest, String withheld) {}
