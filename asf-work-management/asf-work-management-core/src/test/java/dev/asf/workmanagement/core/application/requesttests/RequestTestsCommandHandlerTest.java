package dev.asf.workmanagement.core.application.requesttests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.TestsRejection;
import dev.asf.workmanagement.core.domain.event.IntentReceivedEvent;
import dev.asf.workmanagement.core.application.FakeProjects;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class RequestTestsCommandHandlerTest {

    private final Repository repository = new Repository();
    private final Sandboxes sandboxes = new Sandboxes();
    private final FakeProjects projects = new FakeProjects();
    private boolean workflowConfigured = true;
    private boolean measured = true;

    @Test
    void createsAWorkItemWithTheWorkflowForTests() {
        var response = handle("demo", "src/main/java", "  Mind the edge cases ");

        assertTrue(response.isSuccess());
        var workItem = repository.created.getFirst();
        assertEquals(workItem.id(), response.getResponse());
        assertEquals(new WorkflowRef("tests", "1.0.0"), workItem.workflow());
        assertEquals("Raise the test coverage of src/main/java\n\nMind the edge cases", workItem.description());
        var event = assertInstanceOf(IntentReceivedEvent.class, workItem.getEvents().iterator().next());
        assertEquals("me", event.requester());
    }

    @Test
    void aRepositoryOfAnotherProjectLooksLikeAnUnknownOne() {
        projects.ofRepositories.put("demo", "theirs");
        assertEquals(
                new TestsRejection.Invalid("repository: 'demo' is not configured"),
                handle("demo", ".", null).getResponse());

        projects.ofRepositories.put("demo", "mine");
        // No reason is needed, also where intents need one.
        projects.iterations = new dev.asf.projectworkflow.api.ProjectView.Iterations(
                true, 2, java.math.BigDecimal.TEN, java.math.BigDecimal.TEN, 60, null);
        assertTrue(handle("demo", ".", null).isSuccess());
        assertEquals("mine", repository.created.getFirst().project());
        assertEquals("tests", repository.created.getFirst().workflow().name());
    }

    @Test
    void acceptsTheWholeRepositoryWithoutNotes() {
        assertTrue(handle("demo", ".", null).isSuccess());
        assertEquals("Raise the test coverage of .", repository.created.getFirst().description());
    }

    @Test
    void refusesAPathThatIsNotInsideTheRepository() {
        for (var path : List.of("../x", "a/../b", "..", "/etc", "a\nb", "a\0", "a".repeat(201), " ")) {
            var rejection = assertInstanceOf(TestsRejection.Invalid.class, handle("demo", path, null).getResponse());
            assertTrue(rejection.reason().startsWith("path:"), rejection.reason());
        }
        assertTrue(handle("demo", "a".repeat(200), null).isSuccess());
        assertEquals(1, repository.created.size());
    }

    @Test
    void namesTheReasonOfEachRefusalAndCreatesNothing() {
        assertEquals(
                new TestsRejection.Invalid("repository: 'missing' is not configured"),
                handle("missing", ".", null).getResponse());

        measured = false;
        var unmeasured = assertInstanceOf(TestsRejection.Refused.class, handle("demo", ".", null).getResponse());
        assertTrue(unmeasured.reason().contains("'demo'")
                && unmeasured.reason().contains("asf.sandbox.repositories.demo.coverage"), unmeasured.reason());

        workflowConfigured = false;
        var unavailable = assertInstanceOf(TestsRejection.Refused.class, handle("demo", ".", null).getResponse());
        assertTrue(unavailable.reason().contains("no workflow"), unavailable.reason());

        sandboxes.failure = new SandboxException(Reason.UNAVAILABLE, "down");
        assertEquals(new TestsRejection.Unavailable(), handle("demo", ".", null).getResponse());
        assertTrue(repository.created.isEmpty());
    }

    private org.albertsanso.commons.command.DomainCommandResponse handle(String name, String path, String notes) {
        return new RequestTestsCommandHandler(
                        repository, sandboxes, projects, new TestsWorkflows(), _ -> measured, Clock.systemUTC())
                .handle(new RequestTestsCommand("api", "me", name, path, notes));
    }

    private class TestsWorkflows implements Workflows {

        @Override
        public CompiledWorkflow current() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CompiledWorkflow> current(WorkKind kind) {
            return kind == WorkKind.TESTS && workflowConfigured
                    ? Optional.of(new CompiledWorkflow(
                            "tests", "1.0.0", List.of(new CompiledWorkflow.Stage("write", "test-writer"))))
                    : Optional.empty();
        }

        @Override
        public Optional<CompiledWorkflow> find(WorkflowRef ref) {
            throw new UnsupportedOperationException();
        }
    }

    private static class Repository implements WorkItemRepository {

        final List<WorkItem> created = new ArrayList<>();

        @Override
        public void create(Intent intent, WorkItem workItem) {
            created.add(workItem);
        }

        @Override
        public void create(Intent intent, WorkItem workItem, Runnable alongside) {
            alongside.run();
            created.add(workItem);
        }

        @Override
        public Optional<WorkItem> find(WorkItemId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<String> findRequester(UUID intentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean update(WorkItemId id, Consumer<WorkItem> change) {
            throw new UnsupportedOperationException();
        }
    }

    private static class Sandboxes implements SandboxApi {

        SandboxException failure;

        @Override
        public List<String> repositories() {
            if (failure != null) {
                throw failure;
            }
            return List.of("demo");
        }

        @Override
        public void create(SandboxSpec spec) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<dev.asf.execution.api.EgressRequest> egress(SandboxId id) {
            return java.util.List.of();
        }

        @Override
        public void destroy(SandboxId id) {
            throw new UnsupportedOperationException();
        }
    }
}
