package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/** The one place that decides who sees which project, and whose approver role counts there. */
public class ProjectAccessPolicy {

    private final ProjectRepository projects;
    private final People people;

    public ProjectAccessPolicy(ProjectRepository projects, People people) {
        this.projects = projects;
        this.people = people;
    }

    /** Somebody who is no user, such as one who was removed, has access to nothing. */
    public ProjectAccess accessOf(String user) {
        return people.find(user)
                .map(person -> {
                    if (person.everyProject()) {
                        return new ProjectAccess(true, Set.of());
                    }
                    var keys = new HashSet<>(projects.ofMember(user));
                    keys.add(ProjectKey.DEFAULT);
                    return new ProjectAccess(false, keys);
                })
                .orElse(ProjectAccess.NONE);
    }

    /** Whether this user may submit intents to the project: whoever sees all projects and is no operator only reads. */
    public boolean maySubmit(String user, ProjectKey key) {
        return people.find(user).filter(person -> person.operator() || !person.everyProject()).isPresent()
                && accessOf(user).allows(key);
    }

    /**
     * The approver roles that this user has and that the project assigns to them; in the default project, all that
     * they have.
     */
    public Set<String> approverRolesOf(String user, ProjectKey key) {
        var held = people.find(user).map(person -> person.approverRoles()).orElse(Set.of());
        if (key.isDefault() || held.isEmpty()) {
            return held;
        }
        return projects.find(key)
                .map(project -> held.stream()
                        .filter(role -> project.settings().approversFor(role).contains(user))
                        .collect(Collectors.toUnmodifiableSet()))
                .orElse(Set.of());
    }
}
