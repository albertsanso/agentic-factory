package dev.asf.workmanagement.core.application.findrequirements;

import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.BacklogView;
import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Answers with a {@link BacklogView}, or a refusal, which is why it promises no type. */
public class FindRequirementsQueryHandler extends DomainQueryHandler<FindRequirementsQuery, Object> {

    private final PlannedProjects projects;
    private final Backlogs backlogs;

    public FindRequirementsQueryHandler(PlannedProjects projects, Backlogs backlogs) {
        this.projects = projects;
        this.backlogs = backlogs;
    }

    @Override
    public DomainQueryResponse<Object> handle(FindRequirementsQuery query) {
        try {
            var project = projects.find(query.project());
            if (project.key().equals(ProjectView.DEFAULT)) {
                return DomainQueryResponse.sucessResponse(new BacklogView(
                        List.of(), false, "The default project has no requirements: set up a project for them"));
            }
            return DomainQueryResponse.sucessResponse(new BacklogView(
                    backlogs.of(project.key()).summaries(),
                    projects.maySubmit(query.user(), project.key()),
                    null));
        } catch (PlanningRefusedException e) {
            return DomainQueryResponse.failResponse(e.refusal());
        }
    }
}
