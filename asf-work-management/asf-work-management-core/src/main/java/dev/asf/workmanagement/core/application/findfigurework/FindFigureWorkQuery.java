package dev.asf.workmanagement.core.application.findfigurework;

import dev.asf.workmanagement.core.DeliveryFigure;
import dev.asf.workmanagement.core.Period;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with a list of {@code DeliveryFigures.Contribution}: the work items that the figure counts for the same user,
 * projects and period.
 */
public class FindFigureWorkQuery extends DomainQuery {

    private final String user;
    private final Set<String> projects;
    private final Period period;
    private final DeliveryFigure figure;

    public FindFigureWorkQuery(String user, Set<String> projects, Period period, DeliveryFigure figure) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
        this.projects = Set.copyOf(projects);
        this.period = period;
        this.figure = figure;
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

    public DeliveryFigure figure() {
        return figure;
    }
}
