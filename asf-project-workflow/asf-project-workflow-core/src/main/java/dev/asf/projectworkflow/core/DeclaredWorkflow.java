package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.IterationRules;
import dev.asf.projectworkflow.core.domain.model.Stage;
import java.util.List;

/**
 * What one file declares, before anything about its content is checked. {@code result} is null if the file does
 * not name one, and so are {@code feedbackTo}, {@code description} and {@code iterations}.
 */
public record DeclaredWorkflow(
        String file, String name, String version, List<Stage> stages, String result, String feedbackTo,
        WorkflowDescription description, IterationRules iterations) {

    public DeclaredWorkflow(
            String file, String name, String version, List<Stage> stages, String result, String feedbackTo,
            WorkflowDescription description) {
        this(file, name, version, stages, result, feedbackTo, description, null);
    }

    public DeclaredWorkflow(
            String file, String name, String version, List<Stage> stages, String result, String feedbackTo) {
        this(file, name, version, stages, result, feedbackTo, null);
    }

    public DeclaredWorkflow(String file, String name, String version, List<Stage> stages, String result) {
        this(file, name, version, stages, result, null);
    }

    public DeclaredWorkflow(String file, String name, String version, List<Stage> stages) {
        this(file, name, version, stages, null);
    }
}
