package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ContextPack;
import java.time.Instant;

/** A recorded context pack with the run that it belongs to. */
public record RecordedContextPack(
        String stage, String agentRole, AgentVersionNumber agentVersion, Instant recorded, ContextPack pack) {}
