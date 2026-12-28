package dev.asf.preview.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;

/**
 * Somebody who opened the preview of a work item, from a session of the portal. It holds no right: each request asks
 * whether the session still stands and whether the person has access.
 */
public record Visit(WorkItemId workItemId, String user, String session) {}
