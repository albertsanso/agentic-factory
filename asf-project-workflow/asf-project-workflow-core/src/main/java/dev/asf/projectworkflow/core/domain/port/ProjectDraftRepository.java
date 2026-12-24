package dev.asf.projectworkflow.core.domain.port;

import dev.asf.projectworkflow.core.domain.model.ProjectDraft;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.util.List;
import java.util.Optional;

/** Setups that are not finished. That of a project is removed together with storing the project. */
public interface ProjectDraftRepository {

    Optional<ProjectDraft> find(ProjectKey key);

    /** Replaces one with the same key. False, having stored nothing, if there is a project with this key. */
    boolean save(ProjectDraft draft);

    void delete(ProjectKey key);

    /** In alphabetical order. */
    List<ProjectKey> keys();
}
