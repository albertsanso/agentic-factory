package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Map;
import java.util.UUID;

/** A person agreed to an action on production: it is to be started, once. */
public record ActionRequested(
        UUID incidentId,
        WorkItemId workItemId,
        String repository,
        String runbook,
        String version,
        String action,
        String workflow,
        String ref,
        Map<String, String> inputs)
        implements DomainEvent {}
