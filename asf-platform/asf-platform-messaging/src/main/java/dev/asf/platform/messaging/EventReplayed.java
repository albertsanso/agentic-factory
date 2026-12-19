package dev.asf.platform.messaging;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/**
 * An operator made an event that was set aside due again. {@code workItemId} is the one named by the payload of that
 * event, and null if it names none.
 */
public record EventReplayed(UUID replayedEventId, String replayedType, String actor, WorkItemId workItemId)
        implements DomainEvent {}
