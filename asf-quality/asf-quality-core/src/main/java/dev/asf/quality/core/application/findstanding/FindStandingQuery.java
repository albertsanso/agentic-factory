package dev.asf.quality.core.application.findstanding;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** How a version stands against the released one; with {@code released} null, only whether it has a complete evaluation. */
public class FindStandingQuery extends DomainQuery {

    private final String role;
    private final String version;
    private final String released;

    public FindStandingQuery(String role, String version, String released) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.version = version;
        this.released = released;
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }

    public String released() {
        return released;
    }
}
