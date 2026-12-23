package dev.asf.quality.core.domain.event;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/**
 * An evaluation is complete or incomplete. Other contexts see it as {@code EvaluationEnded}. {@code runs} are the
 * runs of its trials.
 */
public class EvaluationEndedEvent extends DomainEvent {

    private final UUID evaluationId;
    private final String role;
    private final String version;
    private final boolean complete;
    private final List<UUID> runs;

    private EvaluationEndedEvent(UUID evaluationId, String role, String version, boolean complete, List<UUID> runs) {
        super(ZonedDateTime.now(), evaluationId.toString());
        this.evaluationId = evaluationId;
        this.role = role;
        this.version = version;
        this.complete = complete;
        this.runs = runs;
    }

    public static EvaluationEndedEvent of(
            UUID evaluationId, String role, String version, boolean complete, List<UUID> runs) {
        return new EvaluationEndedEvent(evaluationId, role, version, complete, List.copyOf(runs));
    }

    public UUID evaluationId() {
        return evaluationId;
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }

    public boolean complete() {
        return complete;
    }

    public List<UUID> runs() {
        return runs;
    }
}
