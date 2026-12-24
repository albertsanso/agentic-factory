package dev.asf.governance.core.application.findpolicycomparison;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the {@code PolicyComparison} of a version with the active one, or fails if there is no such
 * version. It names work items only if {@code user} sees every project or decides about policies.
 */
public class FindPolicyComparisonQuery extends DomainQuery {

    private final String version;
    private final String user;

    public FindPolicyComparisonQuery(String version, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.version = version;
        this.user = user;
    }

    public String user() {
        return user;
    }

    public String version() {
        return version;
    }
}
