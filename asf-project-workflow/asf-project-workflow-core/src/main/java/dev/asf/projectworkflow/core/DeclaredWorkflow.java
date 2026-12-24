package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.Stage;
import java.util.List;

/**
 * What one file declares, before anything about its content is checked. {@code result} is null if the file does
 * not name one, and so are {@code feedbackTo} and {@code description}.
 */
public record DeclaredWorkflow(
        String file, String name, String version, List<Stage> stages, String result, String feedbackTo,
        WorkflowDescription description) {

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
