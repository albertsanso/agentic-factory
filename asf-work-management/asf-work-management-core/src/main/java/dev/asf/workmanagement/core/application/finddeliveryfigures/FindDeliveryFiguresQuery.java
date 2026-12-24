package dev.asf.workmanagement.core.application.finddeliveryfigures;

import dev.asf.workmanagement.core.Period;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code DeliveryFigures} of the projects that {@code user} may see; without any named, of all these. */
public class FindDeliveryFiguresQuery extends DomainQuery {

    private final String user;
    private final Set<String> projects;
    private final Period period;

    public FindDeliveryFiguresQuery(String user, Set<String> projects, Period period) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
        this.projects = Set.copyOf(projects);
        this.period = period;
    }

    public String user() {
        return user;
    }

    public Set<String> projects() {
        return projects;
    }

    public Period period() {
        return period;
    }
}
