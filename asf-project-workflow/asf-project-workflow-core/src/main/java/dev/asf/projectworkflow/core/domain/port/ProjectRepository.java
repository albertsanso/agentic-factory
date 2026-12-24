package dev.asf.projectworkflow.core.domain.port;

import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ProjectRepository {

    enum Saved {
        SAVED,
        /** Another project has this key. */
        KEY_TAKEN,
        /** Another project has one of the repositories. */
        REPOSITORY_TAKEN,
        /** Somebody changed the project since it was loaded. */
        OUTDATED
    }

    /** Stores a new project, or nothing at all. */
    Saved add(Project project);

    /** Stores a changed project if its revision is still the stored one, or nothing at all. */
    Saved update(Project project);

    Optional<Project> find(ProjectKey key);

    Optional<Project> findByRepository(String repository);

    /** In the order of their keys. */
    List<Project> all();

    /** The projects that name this user as a member. */
    Set<ProjectKey> ofMember(String user);
}
