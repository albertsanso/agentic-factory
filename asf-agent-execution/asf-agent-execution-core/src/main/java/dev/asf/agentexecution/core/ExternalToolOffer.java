package dev.asf.agentexecution.core;

/** An external tool of an agent version: the digest of what is offered, or why it is withheld. */
public record ExternalToolOffer(String name, String digest, String withheld) {}
