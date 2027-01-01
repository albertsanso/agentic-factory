package dev.asf.governance.core.application.findmergesamples;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code MergeSampleDetails} that wait in the projects that {@code user} sees, the longest waiting first. */
public class FindMergeSamplesQuery extends DomainQuery {

    private final String user;

    public FindMergeSamplesQuery(String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
    }

    public String user() {
        return user;
    }
}
