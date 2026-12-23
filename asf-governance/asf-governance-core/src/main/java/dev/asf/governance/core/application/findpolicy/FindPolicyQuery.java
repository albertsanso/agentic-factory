package dev.asf.governance.core.application.findpolicy;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code PolicyDetails} of a version, or fails if there is no such version. */
public class FindPolicyQuery extends DomainQuery {

    private final String version;

    public FindPolicyQuery(String version) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.version = version;
    }

    public String version() {
        return version;
    }
}
