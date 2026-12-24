package dev.asf.governance.core.application.findactivepolicy;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ActivePolicyDetails}. */
public class FindActivePolicyQuery extends DomainQuery {

    public FindActivePolicyQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
