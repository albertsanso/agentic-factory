package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.IterationRules;
import dev.asf.projectworkflow.core.domain.model.ReleaseRules;
import dev.asf.projectworkflow.core.domain.model.Stage;
import java.util.List;

/**
 * What one file declares, before anything about its content is checked. {@code result} is null if the file does
 * not name one, and so are {@code feedbackTo}, {@code description}, {@code iterations} and {@code release}.
 */
public record DeclaredWorkflow(
        String file, String name, String version, List<Stage> stages, String result, String feedbackTo,
        WorkflowDescription description, IterationRules iterations, ReleaseRules release) {

    public DeclaredWorkflow(
            String file, String name, String version, List<Stage> stages, String result, String feedbackTo,
            WorkflowDescription description, IterationRules iterations) {
        this(file, name, version, stages, result, feedbackTo, description, iterations, null);
    }

    public DeclaredWorkflow(
            String file, String name, String version, List<Stage> stages, String result, String feedbackTo,
            WorkflowDescription description) {
        this(file, name, version, stages, result, feedbackTo, description, null, null);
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
