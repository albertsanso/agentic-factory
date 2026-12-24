package dev.asf.projectworkflow.core.application.checkproject;

import dev.asf.projectworkflow.core.ProposedProject;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ProjectFindings} about settings that nobody has saved yet, or fails if they cannot be checked
 * at the moment. {@code existing} says whether they are for a project that exists; one that does not is checked as a new one. */
public class CheckProjectQuery extends DomainQuery {

    private final String key;
    private final boolean existing;
    private final ProposedProject proposed;

    public CheckProjectQuery(String key, boolean existing, ProposedProject proposed) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.existing = existing;
        this.proposed = proposed;
    }

    public String key() {
        return key;
    }

    public boolean existing() {
        return existing;
    }

    public ProposedProject proposed() {
        return proposed;
    }
}
