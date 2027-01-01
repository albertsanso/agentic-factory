package dev.asf.workmanagement.core.application.findissuework;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The work that a label of an issue started; answers with its {@code WorkItemId}, or without success. */
public class FindIssueWorkQuery extends DomainQuery {

    private final String label;

    public FindIssueWorkQuery(String label) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.label = label;
    }

    public String label() {
        return label;
    }
}
