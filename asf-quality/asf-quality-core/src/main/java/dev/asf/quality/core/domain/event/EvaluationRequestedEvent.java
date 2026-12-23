package dev.asf.quality.core.domain.event;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A person asked for an evaluation, or to continue one. Other contexts see it as {@code EvaluationRequested}. */
public class EvaluationRequestedEvent extends DomainEvent {

    private final UUID evaluationId;
    private final String role;
    private final String version;
    private final String actor;

    private EvaluationRequestedEvent(UUID evaluationId, String role, String version, String actor) {
        super(ZonedDateTime.now(), evaluationId.toString());
        this.evaluationId = evaluationId;
        this.role = role;
        this.version = version;
        this.actor = actor;
    }

    public static EvaluationRequestedEvent of(UUID evaluationId, String role, String version, String actor) {
        return new EvaluationRequestedEvent(evaluationId, role, version, actor);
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

    public String actor() {
        return actor;
    }
}
