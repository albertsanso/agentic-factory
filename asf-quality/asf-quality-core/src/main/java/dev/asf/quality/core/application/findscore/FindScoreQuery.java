package dev.asf.quality.core.application.findscore;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code Score} of a version. */
public class FindScoreQuery extends DomainQuery {

    private final String role;
    private final String version;

    public FindScoreQuery(String role, String version) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.version = version;
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }
}
