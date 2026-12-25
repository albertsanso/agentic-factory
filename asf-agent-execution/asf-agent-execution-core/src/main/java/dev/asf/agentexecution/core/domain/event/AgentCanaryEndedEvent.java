package dev.asf.agentexecution.core.domain.event;

import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import dev.asf.agentexecution.core.domain.model.CanaryLimit;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** New work gets the released version again, or for good. Other contexts see it as {@code AgentCanaryEnded}. */
public class AgentCanaryEndedEvent extends DomainEvent {

    private final UUID canaryId;
    private final String role;
    private final String version;
    private final CanaryStatus outcome;
    private final CanaryLimit exceeded;
    private final CanaryFigures figures;
    private final String actor;

    private AgentCanaryEndedEvent(
            UUID canaryId,
            String role,
            String version,
            CanaryStatus outcome,
            CanaryLimit exceeded,
            CanaryFigures figures,
            String actor) {
        super(ZonedDateTime.now(), canaryId.toString());
        this.canaryId = canaryId;
        this.role = role;
        this.version = version;
        this.outcome = outcome;
        this.exceeded = exceeded;
        this.figures = figures;
        this.actor = actor;
    }

    public static AgentCanaryEndedEvent of(
            UUID canaryId,
            String role,
            String version,
            CanaryStatus outcome,
            CanaryLimit exceeded,
            CanaryFigures figures,
            String actor) {
        return new AgentCanaryEndedEvent(canaryId, role, version, outcome, exceeded, figures, actor);
    }

    public UUID canaryId() {
        return canaryId;
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }

    public CanaryStatus outcome() {
        return outcome;
    }

    /** Null unless it fell back. */
    public CanaryLimit exceeded() {
        return exceeded;
    }

    public CanaryFigures figures() {
        return figures;
    }

    /** Null if it fell back. */
    public String actor() {
        return actor;
    }
}
