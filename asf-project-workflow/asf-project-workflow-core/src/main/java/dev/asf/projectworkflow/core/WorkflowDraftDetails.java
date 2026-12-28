package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import java.util.List;
import java.util.Set;

/**
 * A draft with what its form shows. {@code text} is the definition that publishing would add, as a definition file, or
 * null while the entries are not yet one.
 */
public record WorkflowDraftDetails(WorkflowDraft draft, String text, Choices choices) {

    /**
     * What the form can offer. {@code keeping} roles change the code, the others only judge; {@code specifying} ones
     * write a specification and {@code planning} ones a plan.
     */
    public record Choices(
            Set<String> agents,
            Set<String> keeping,
            Set<String> specifying,
            Set<String> planning,
            List<String> checks,
            List<String> severities,
            List<String> approverRoles,
            List<ProjectChoice> projects) {}

    public record ProjectChoice(String key, String name, String workflow) {}
}
