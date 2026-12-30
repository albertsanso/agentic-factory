package dev.asf.workmanagement.core.application.finditeration;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.IterationReader;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Answers with {@code IterationDetails}, or a refusal, which is why it promises no type. */
public class FindIterationQueryHandler extends DomainQueryHandler<FindIterationQuery, Object> {

    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;
    private final IterationReader reader;

    public FindIterationQueryHandler(
            PlannedProjects projects,
            Backlogs backlogs,
            IterationPlans plans,
            IterationReader reader) {
        this.projects = projects;
        this.backlogs = backlogs;
        this.plans = plans;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<Object> handle(FindIterationQuery query) {
        try {
            var project = projects.find(query.project());
            // Before the iteration, see IterationReader.read.
            var proposals = reader.proposals(project.key(), query.number());
            return DomainQueryResponse.sucessResponse(reader.read(
                    project,
                    plans.required(project.key(), query.number()),
                    backlogs.of(project.key()),
                    query.user(),
                    proposals));
        } catch (PlanningRefusedException e) {
            return DomainQueryResponse.failResponse(e.refusal());
        }
    }
}
