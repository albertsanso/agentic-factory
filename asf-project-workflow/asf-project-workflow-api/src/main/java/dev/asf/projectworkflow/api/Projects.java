package dev.asf.projectworkflow.api;

import java.util.Optional;
import java.util.Set;

/** The projects, for other contexts. Each answer is the state of now, so a change applies at once. */
public interface Projects {

    /** The project that new work of this repository belongs to: the default one if no other names it. */
    ProjectView ofRepository(String repository);

    /** Also finds the default project. */
    Optional<ProjectView> find(String key);

    /** The configured names of the repositories of a project; none for the default one, which has the others. */
    default Set<String> repositoriesOf(String project) {
        throw new UnsupportedOperationException();
    }

    /** What this user may see. */
    ProjectAccess accessOf(String user);

    /** Whether this user may submit intents to this project. Those who only read may not. */
    default boolean maySubmit(String user, String project) {
        throw new UnsupportedOperationException();
    }

    /** The approver roles that count for this user in this project. */
    Set<String> approverRolesOf(String user, String project);

    /**
     * Gives the project the workflow version that waits for the end of its iteration, if there is one, no iteration holds
     * the project and it fits. Repeating it changes nothing.
     */
    default void settleWorkflow(String project) {}

    /** The risk classes that projects have. */
    Set<String> riskClassesInUse();
}
