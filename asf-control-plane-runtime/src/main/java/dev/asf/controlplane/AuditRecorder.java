package dev.asf.controlplane;

import dev.asf.governance.core.application.recordauditentry.RecordAuditEntryCommand;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.OutboxRecorder;
import java.time.Clock;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes the journal entry of an event in the transaction that appends the event. It throws when the entry cannot
 * be written, because a bus may answer with a failure instead of throwing, and a failure must stop the action.
 */
class AuditRecorder implements OutboxRecorder {

    private final CommandBus commands;
    private final Clock clock;

    AuditRecorder(CommandBus commands, Clock clock) {
        this.commands = commands;
        this.clock = clock;
    }

    @Override
    public void record(UUID eventId, DomainEvent event) {
        AuditEvents.of(event).ifPresent(mapped -> {
            var response = commands.push(new RecordAuditEntryCommand(
                    eventId,
                    clock.instant(),
                    mapped.type(),
                    mapped.workItemId(),
                    mapped.runId(),
                    mapped.actor(),
                    mapped.source(),
                    text(mapped.detail())));
            if (!response.isSuccess()) {
                throw new IllegalStateException(
                        "The audit journal refused the entry of " + mapped.type() + ": " + response.getResponse());
            }
        });
    }

    private static Map<String, String> text(Map<String, Object> detail) {
        var fields = new LinkedHashMap<String, String>();
        detail.forEach((name, value) -> fields.put(name, String.valueOf(value)));
        return fields;
    }
}
