package dev.asf.governance.core.application.findpolicycomparison;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code PolicyComparison} of a version with the active one, or fails if there is no such version. */
public class FindPolicyComparisonQuery extends DomainQuery {

    private final String version;

    public FindPolicyComparisonQuery(String version) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.version = version;
    }

    public String version() {
        return version;
    }
}
