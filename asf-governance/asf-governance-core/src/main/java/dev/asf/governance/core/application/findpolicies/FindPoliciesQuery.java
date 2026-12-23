package dev.asf.governance.core.application.findpolicies;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code PolicyVersions}. */
public class FindPoliciesQuery extends DomainQuery {

    public FindPoliciesQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
