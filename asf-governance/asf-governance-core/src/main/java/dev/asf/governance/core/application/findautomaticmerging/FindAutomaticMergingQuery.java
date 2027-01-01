package dev.asf.governance.core.application.findautomaticmerging;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the {@code SwitchDetails} of the last use of the switch, or fails if it was never used. Who used it,
 * when and why is left out for those who are no operator, auditor or security approver.
 */
public class FindAutomaticMergingQuery extends DomainQuery {


    private final String user;

    /** {@code user} is who reads it, or null for the factory itself, which sees all. */
    public FindAutomaticMergingQuery(String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
    }

    public String user() {
        return user;
    }
}
