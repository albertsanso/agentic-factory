package dev.asf.workmanagement.core.application.findrequirement;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementReader;
import dev.asf.workmanagement.core.RequirementRules;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Answers with {@code RequirementDetails}, or a refusal, which is why it promises no type. */
public class FindRequirementQueryHandler extends DomainQueryHandler<FindRequirementQuery, Object> {

    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final RequirementReader reader;

    public FindRequirementQueryHandler(PlannedProjects projects, Backlogs backlogs, RequirementReader reader) {
        this.projects = projects;
        this.backlogs = backlogs;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<Object> handle(FindRequirementQuery query) {
        try {
            var project = projects.find(query.project());
            var backlog = backlogs.of(project.key());
            return DomainQueryResponse.sucessResponse(reader.read(
                    project, backlog, RequirementRules.required(backlog, query.number()), query.user()));
        } catch (PlanningRefusedException e) {
            return DomainQueryResponse.failResponse(e.refusal());
        }
    }
}
