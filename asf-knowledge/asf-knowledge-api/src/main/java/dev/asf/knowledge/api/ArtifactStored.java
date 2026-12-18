package dev.asf.knowledge.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/** An artifact was stored. {@code runId} is null if no run produced it. Nothing subscribes to it yet. */
public record ArtifactStored(
        UUID artifactId, WorkItemId workItemId, String stage, String type, int version, RunId runId)
        implements DomainEvent {}
