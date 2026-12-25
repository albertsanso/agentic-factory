package dev.asf.agentexecution.core.application.findversionrefusal;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with why no run may use a version, those of evaluations included, or with an empty {@code Optional} if runs may. */
public class FindVersionRefusalQuery extends DomainQuery {

    private final String role;
    private final String version;

    public FindVersionRefusalQuery(String role, String version) {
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
