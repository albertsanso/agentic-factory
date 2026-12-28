package dev.asf.projectworkflow.core.application.publishworkflows;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.application.InMemoryWorkflowDefinitions;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PublishWorkflowsCommandHandlerTest {

    private final InMemoryWorkflowDefinitions repository = new InMemoryWorkflowDefinitions();
    private final PublishWorkflowsCommandHandler handler = new PublishWorkflowsCommandHandler(repository);

    @Test
    void storesANewVersion() {
        var definition = definition("1.0.0", "implement");

        assertTrue(handler.handle(new PublishWorkflowsCommand(List.of(definition))).isSuccess());

        assertEquals(definition, repository.stored.get(definition.ref()));
    }

    @Test
    void changesNothingForTheSameContent() {
        handler.handle(new PublishWorkflowsCommand(List.of(definition("1.0.0", "implement"))));

        var again = handler.handle(new PublishWorkflowsCommand(List.of(definition("1.0.0", "implement"))));

        assertTrue(again.isSuccess());
        assertEquals(0, again.getResponse());
        assertEquals(1, repository.stored.size());
    }

    @Test
    void refusesOtherContentAndStoresNothingThen() {
        var published = definition("1.0.0", "implement");
        handler.handle(new PublishWorkflowsCommand(List.of(published)));

        var response = handler.handle(new PublishWorkflowsCommand(
                List.of(definition("1.1.0", "implement"), definition("1.0.0", "implement", "test"))));

        assertFalse(response.isSuccess());
        assertEquals(
                "simple@1.0.0 is published with other content. A change needs a new version.",
                response.getResponse());
        assertEquals(List.of(published), List.copyOf(repository.stored.values()));
    }

    @Test
    void refusesANewFileWithANumberOfThePortal() {
        var definition = definition("2.0.1000", "implement");

        var response = handler.handle(new PublishWorkflowsCommand(
                List.of(definition), Map.of(definition.ref(), "simple-own.yaml")));

        assertFalse(response.isSuccess());
        assertEquals(
                "simple-own.yaml defines simple@2.0.1000, whose last number is in the range of versions from the "
                        + "portal: it must be below 1000.",
                response.getResponse());
        assertTrue(repository.stored.isEmpty());
    }

    @Test
    void acceptsAFileWithSuchANumberThatIsAlreadyPublished() {
        var definition = definition("2.0.1000", "implement");
        repository.add(List.of(definition));

        assertTrue(handler.handle(new PublishWorkflowsCommand(List.of(definition))).isSuccess());
    }

    private static WorkflowDefinition definition(String version, String... stages) {
        return new WorkflowDefinition(
                new WorkflowRef("simple", version),
                Arrays.stream(stages).map(id -> new Stage(id, "coder")).toList());
    }

}
