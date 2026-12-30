package dev.asf.changedelivery.core.application.findauditpack;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with an {@code AuditPackDetails}. With {@code wholePack} the user must be somebody who may have all of it;
 * without it, only the traceability matrix is meant, which everybody with access sees.
 */
public class FindAuditPackQuery extends DomainQuery {

    private final String project;
    private final int number;
    private final String user;
    private final boolean wholePack;

    public FindAuditPackQuery(String project, int number, String user, boolean wholePack) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.user = user;
        this.wholePack = wholePack;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String user() {
        return user;
    }

    public boolean wholePack() {
        return wholePack;
    }
}
