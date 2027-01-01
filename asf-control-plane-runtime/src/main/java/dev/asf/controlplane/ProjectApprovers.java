package dev.asf.controlplane;

import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.core.domain.model.Person;
import dev.asf.quality.core.domain.port.SecurityApprovers;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemView;
import java.util.Set;

/** Who may decide: the users file says who can, and the project of the work who does. */
final class ProjectApprovers implements Approvers, SecurityApprovers {

    private static final String SECURITY = "security";

    private final ApiUsers users;
    private final Projects projects;
    private final WorkItemApi workItems;

    ProjectApprovers(ApiUsers users, Projects projects, WorkItemApi workItems) {
        this.users = users;
        this.projects = projects;
        this.workItems = workItems;
    }

    @Override
    public Set<String> rolesOf(String user, WorkItemId workItem) {
        return workItems.find(workItem)
                .map(WorkItemView::project)
                .map(project -> projects.approverRolesOf(user, project))
                .orElse(Set.of());
    }

    @Override
    public Set<String> rolesOf(String user) {
        return users.rolesOf(user);
    }

    @Override
    public boolean isOperator(String user) {
        return users.find(user).filter(Person::operator).isPresent();
    }

    @Override
    public String loginOf(String user) {
        return users.loginOf(user);
    }

    @Override
    public boolean isSecurityApprover(String user, WorkItemId workItem) {
        return rolesOf(user, workItem).contains(SECURITY);
    }
}
