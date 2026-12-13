package dev.asf.orchestrator.core.application.chooseaction;

import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Trigger;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@link Action} that follows from what happened. */
public class ChooseActionQuery extends DomainQuery {

    private final Trigger trigger;

    public ChooseActionQuery(Trigger trigger) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.trigger = trigger;
    }

    public Trigger trigger() {
        return trigger;
    }
}
