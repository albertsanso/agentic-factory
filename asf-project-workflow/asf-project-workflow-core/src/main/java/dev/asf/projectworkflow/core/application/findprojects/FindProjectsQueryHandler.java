package dev.asf.projectworkflow.core.application.findprojects;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.core.ProjectAccessPolicy;
import dev.asf.projectworkflow.core.ProjectReader;
import dev.asf.projectworkflow.core.ProjectsOverview;
import dev.asf.projectworkflow.core.domain.model.Person;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectDraftRepository;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProjectsQueryHandler extends DomainQueryHandler<FindProjectsQuery, ProjectsOverview> {

    private final ProjectRepository projects;
    private final ProjectDraftRepository drafts;
    private final ProjectAccessPolicy access;
    private final ProjectReader reader;
    private final People people;
    private final SandboxApi sandboxes;

    public FindProjectsQueryHandler(
            ProjectRepository projects,
            ProjectDraftRepository drafts,
            ProjectAccessPolicy access,
            ProjectReader reader,
            People people,
            SandboxApi sandboxes) {
        this.projects = projects;
        this.drafts = drafts;
        this.access = access;
        this.reader = reader;
        this.people = people;
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainQueryResponse<ProjectsOverview> handle(FindProjectsQuery query) {
        var allowed = access.accessOf(query.user());
        var visible = projects.all().stream()
                .filter(project -> allowed.allows(project.key()))
                .map(reader::read)
                .toList();
        var operator = people.find(query.user()).filter(Person::operator).isPresent();
        return DomainQueryResponse.sucessResponse(new ProjectsOverview(
                visible, operator ? new ProjectsOverview.Setup(withoutProject(), drafts.keys()) : null));
    }

    private List<String> withoutProject() {
        try {
            return sandboxes.repositories().stream()
                    .filter(repository -> projects.findByRepository(repository).isEmpty())
                    .toList();
        } catch (SandboxException e) {
            return null;
        }
    }
}
