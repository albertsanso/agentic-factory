package dev.asf.governance.core.application;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Projects for tests: the default one, and those that a test adds. Everybody has access as {@code access} says. */
public class FakeProjects implements Projects {

    public final Map<String, ProjectView> projects = new HashMap<>();
    public ProjectAccess access = ProjectAccess.EVERY;
    public Set<String> classesInUse = Set.of();

    public FakeProjects() {
        add(ProjectView.DEFAULT, null, null, null, Map.of());
    }

    public void add(
            String key,
            String riskClass,
            BigDecimal workItemBudget,
            BigDecimal runBudget,
            Map<String, RiskTier> approvals) {
        projects.put(
                key,
                new ProjectView(
                        key, key, riskClass, new WorkflowRef("simple", "1.0.0"), workItemBudget, runBudget, approvals));
    }

    @Override
    public ProjectView ofRepository(String repository) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<ProjectView> find(String key) {
        return Optional.ofNullable(projects.get(key));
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
        return classesInUse;
    }
}
