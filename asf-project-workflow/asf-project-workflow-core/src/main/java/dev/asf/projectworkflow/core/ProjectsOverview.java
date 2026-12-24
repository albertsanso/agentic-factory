package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.util.List;

/** The projects that somebody has access to, without the default one, and for operators what is left to set up. */
public record ProjectsOverview(List<ProjectDetails> projects, Setup setup) {

    public ProjectsOverview {
        projects = List.copyOf(projects);
    }

    /**
     * {@code withoutProject} are the configured repositories that belong to the default project, or null if they cannot
     * be asked for at the moment. {@code drafts} are the keys of setups that somebody began.
     */
    public record Setup(List<String> withoutProject, List<ProjectKey> drafts) {}
}
