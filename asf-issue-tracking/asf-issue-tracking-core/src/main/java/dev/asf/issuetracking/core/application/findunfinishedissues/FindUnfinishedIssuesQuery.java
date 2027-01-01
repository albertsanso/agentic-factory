package dev.asf.issuetracking.core.application.findunfinishedissues;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a list of {@code UnfinishedIssue}: the labels about which something may still have to be said. */
public class FindUnfinishedIssuesQuery extends DomainQuery {

    public FindUnfinishedIssuesQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
