package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import dev.asf.projectworkflow.core.domain.model.WorkflowVersionNumber;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import java.util.regex.Pattern;

/**
 * A draft as the definition that publishing it would add, with the number it would get. {@code definition} is null if
 * the entries are not yet one, and {@code problem} says why.
 */
public record DraftDefinition(WorkflowRef ref, WorkflowDefinition definition, WorkflowProblem problem) {

    private static final Pattern STAGE = Pattern.compile("^Stage '([^']*)'");

    public static DraftDefinition of(WorkflowDraft draft, WorkflowDefinitionRepository published) {
        var ref = new WorkflowRef(
                draft.name(),
                WorkflowVersionNumber.next(draft.base(), draft.name(), published.versions(draft.name())));
        try {
            var content = draft.content();
            // A draft results in a change, as what it is based on.
            var definition = new WorkflowDefinition(
                    ref, content.stages(), WorkflowResult.CHANGE, content.feedbackTo(), content.iterations(),
                    content.release());
            return new DraftDefinition(ref, definition, null);
        } catch (IllegalArgumentException e) {
            var stage = STAGE.matcher(e.getMessage());
            return new DraftDefinition(
                    ref, null, new WorkflowProblem(stage.find() ? stage.group(1) : null, e.getMessage()));
        }
    }
}
