package dev.asf.operations.core.application.receivealert;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * An alert of a monitor. It answers the ID of the incident, nothing for a resolved alert that has none, and fails
 * with the reason for an alert that is refused.
 */
public class ReceiveAlertCommand extends DomainCommand {

    private final Map<String, String> labels;
    private final Map<String, String> annotations;
    private final String fingerprint;
    private final Instant startsAt;
    private final boolean resolved;

    public ReceiveAlertCommand(
            String fingerprint,
            Map<String, String> labels,
            Map<String, String> annotations,
            Instant startsAt,
            boolean resolved) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.fingerprint = fingerprint;
        this.labels = labels == null ? Map.of() : labels;
        this.annotations = annotations == null ? Map.of() : annotations;
        this.startsAt = startsAt;
        this.resolved = resolved;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public Map<String, String> labels() {
        return labels;
    }

    public Map<String, String> annotations() {
        return annotations;
    }

    public Instant startsAt() {
        return startsAt;
    }

    public boolean resolved() {
        return resolved;
    }
}
