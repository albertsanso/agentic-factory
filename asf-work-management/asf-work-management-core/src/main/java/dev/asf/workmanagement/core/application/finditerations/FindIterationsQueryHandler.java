package dev.asf.workmanagement.core.application.finditerations;

import dev.asf.workmanagement.core.IterationReader;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Answers with an {@code IterationsView}, or a refusal, which is why it promises no type. */
public class FindIterationsQueryHandler extends DomainQueryHandler<FindIterationsQuery, Object> {

    private final PlannedProjects projects;
    private final IterationReader reader;

    public FindIterationsQueryHandler(PlannedProjects projects, IterationReader reader) {
        this.projects = projects;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<Object> handle(FindIterationsQuery query) {
        try {
            return DomainQueryResponse.sucessResponse(reader.all(projects.find(query.project()), query.user()));
        } catch (PlanningRefusedException e) {
            return DomainQueryResponse.failResponse(e.refusal());
        }
    }
}
