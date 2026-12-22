package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.Stage;
import java.util.List;

/**
 * What one file declares, before anything about its content is checked. {@code result} is null if the file does
 * not name one.
 */
public record DeclaredWorkflow(String file, String name, String version, List<Stage> stages, String result) {

    public DeclaredWorkflow(String file, String name, String version, List<Stage> stages) {
        this(file, name, version, stages, null);
    }
}
