package dev.asf.projectworkflow.core.application.findworkflow;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.AgentRoles;
import dev.asf.projectworkflow.core.DeclaredWorkflow;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.application.InMemoryWorkflowDefinitions;
import dev.asf.projectworkflow.core.application.findcurrentworkflow.FindCurrentWorkflowQuery;
import dev.asf.projectworkflow.core.application.findcurrentworkflow.FindCurrentWorkflowQueryHandler;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkKind;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FindWorkflowQueryHandlerTest {

    private final InMemoryWorkflowDefinitions repository = new InMemoryWorkflowDefinitions();

    @Test
    void findsAVersionWithoutAFileAndStartsNewWorkWithOneThatHasIt() {
        var removed = definition("2.0.0", "implement", "test");
        var present = definition("1.0.0", "implement");
        repository.add(List.of(removed, present));
        var catalogue = new WorkflowCatalogue(
                List.of(new DeclaredWorkflow("a.yaml", "simple", "1.0.0", present.stages())),
                new AgentRoles(Set.of("coder"), Set.of("coder")),
                Map.of(WorkKind.INTENT, "simple", WorkKind.REVIEW, "review", WorkKind.TESTS, "tests"),
                "the-directory");

        var found = new FindWorkflowQueryHandler(repository).handle(new FindWorkflowQuery(removed.ref()));
        var current = new FindCurrentWorkflowQueryHandler(catalogue, repository)
                .handle(new FindCurrentWorkflowQuery(WorkKind.INTENT));

        assertEquals(removed, found.getResponse());
        assertEquals(present, current.getResponse());
        assertFalse(new FindCurrentWorkflowQueryHandler(catalogue, repository)
                .handle(new FindCurrentWorkflowQuery(WorkKind.REVIEW))
                .isSuccess());
    }

    @Test
    void failsForAVersionThatWasNeverPublished() {
        var query = new FindWorkflowQuery(new WorkflowRef("simple", "3.0.0"));

        assertFalse(new FindWorkflowQueryHandler(repository).handle(query).isSuccess());
    }

    private static WorkflowDefinition definition(String version, String... stages) {
        return new WorkflowDefinition(
                new WorkflowRef("simple", version),
                Arrays.stream(stages).map(id -> new Stage(id, "coder")).toList());
    }

}
