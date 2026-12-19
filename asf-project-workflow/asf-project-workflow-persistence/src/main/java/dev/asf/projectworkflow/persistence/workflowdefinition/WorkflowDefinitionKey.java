package dev.asf.projectworkflow.persistence.workflowdefinition;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
record WorkflowDefinitionKey(
        @Column(name = "name") String name, @Column(name = "version") String version) implements Serializable {}
