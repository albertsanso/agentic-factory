package dev.asf.workmanagement.core.application;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The default project on {@code simple@1.2.0}, and those that a test adds; {@code me} is a member of {@code mine}. */
public class FakeProjects implements Projects {

    /** The key of the project of each repository that has one. */
    public final Map<String, String> ofRepositories = new HashMap<>();

    public ProjectAccess access = new ProjectAccess(false, Set.of(ProjectView.DEFAULT, "mine"));

    /** How the project {@code mine} iterates, or null. */
    public ProjectView.Iterations iterations;

    /** Those who see every project and submit nothing. */
    public final Set<String> auditors = new java.util.HashSet<>();

    /** Those whom the factory does not know. */
    public final Set<String> unknown = new java.util.HashSet<>();

    @Override
    public boolean maySubmit(String user, String project) {
        return !unknown.contains(user) && !auditors.contains(user) && access.allows(project);
    }

    @Override
    public ProjectView ofRepository(String repository) {
        var key = ofRepositories.getOrDefault(repository, ProjectView.DEFAULT);
        return new ProjectView(
                key, key, null, new WorkflowRef("simple", key.equals(ProjectView.DEFAULT) ? "1.2.0" : "1.1.0"), null,
                null, Map.of(), key.equals(ProjectView.DEFAULT) ? null : iterations);
    }

    @Override
    public Optional<ProjectView> find(String key) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ProjectAccess accessOf(String user) {
        return access;
    }

    @Override
    public Set<String> approverRolesOf(String user, String project) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Set<String> riskClassesInUse() {
        throw new UnsupportedOperationException();
    }
}
