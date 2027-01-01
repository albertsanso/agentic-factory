package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.GateSubject;

/** What waits at the open gate of a work item. */
public record OpenGate(java.util.UUID id, GateSubject subject, String changeDigest) {}
