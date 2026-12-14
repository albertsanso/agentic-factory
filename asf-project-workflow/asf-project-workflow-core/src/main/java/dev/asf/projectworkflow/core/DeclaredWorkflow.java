package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.Stage;
import java.util.List;

/** What one file declares, before anything about its content is checked. */
public record DeclaredWorkflow(String file, String name, String version, List<Stage> stages) {}
