package dev.asf.changedelivery.core.application.finddeployments;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ReleaseDeployments} of one release. */
public class FindDeploymentsQuery extends DomainQuery {

    private final String project;
    private final int number;

    public FindDeploymentsQuery(String project, int number) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }
}
