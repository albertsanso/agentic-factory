package dev.asf.governance.core.application.findpolicyactivations;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with every {@code PolicyActivationDetails}, newest first. */
public class FindPolicyActivationsQuery extends DomainQuery {

    public FindPolicyActivationsQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
