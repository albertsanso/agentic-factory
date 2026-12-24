package dev.asf.workmanagement.core.application.submitintent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import dev.asf.workmanagement.core.IntentRejection.RepositoriesUnavailable;
import dev.asf.workmanagement.core.IntentRejection.UnknownRepository;
import dev.asf.workmanagement.core.IntentRejection.UrgentReasonMissing;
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

class SubmitIntentCommandHandlerTest {

    private final Repository repository = new Repository();
    private final Sandboxes sandboxes = new Sandboxes();
    private final FakeProjects projects = new FakeProjects();
    private final SubmitIntentCommandHandler handler =
            new SubmitIntentCommandHandler(repository, sandboxes, projects, Clock.systemUTC());

    @Test
    void acceptsAConfiguredRepository() {
        var response = handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it"));

        assertTrue(response.isSuccess());
        assertEquals(1, repository.created.size());
        assertEquals(new WorkflowRef("simple", "1.2.0"), repository.created.getFirst().workflow());
    }

    @Test
    void rejectsAnUnknownRepository() {
        var response = handler.handle(new SubmitIntentCommand("api", "me", "missing", "Do it"));

        assertFalse(response.isSuccess());
        assertEquals(new UnknownRepository("missing"), response.getResponse());
        assertTrue(repository.created.isEmpty());
    }

    @Test
    void workStaysInTheProjectAndFollowsItsWorkflow() {
        projects.ofRepositories.put("demo", "mine");
        handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it"));
        projects.ofRepositories.clear();
        handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it"));

        assertEquals("mine", repository.created.getFirst().project());
        assertEquals(new WorkflowRef("simple", "1.1.0"), repository.created.getFirst().workflow());
        assertEquals("default", repository.created.getLast().project());
    }

    @Test
    void aRepositoryOfAnotherProjectLooksLikeAnUnknownOne() {
        projects.ofRepositories.put("demo", "theirs");

        var response = handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it"));

        assertEquals(new UnknownRepository("demo"), response.getResponse());
        assertTrue(repository.created.isEmpty());
    }

    @Test
    void workOutsideAnIterationNeedsAReasonWhereIterationsAreRequired() {
        projects.ofRepositories.put("demo", "mine");
        projects.iterations = iterations(true);
        for (var reason : java.util.Arrays.asList(null, " ")) {
            var refused = handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it", reason));
            assertEquals(new UrgentReasonMissing("mine"), refused.getResponse());
        }
        assertTrue(repository.created.isEmpty());

        assertTrue(handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it", "The shop is down")).isSuccess());
        assertEquals("The shop is down", repository.created.getFirst().urgentReason());
    }

    @Test
    void everywhereElseAReasonIsOptionalAndKept() {
        assertTrue(handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it")).isSuccess());
        projects.ofRepositories.put("demo", "mine");
        assertTrue(handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it")).isSuccess());
        projects.iterations = iterations(false);
        assertTrue(handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it", "Quick")).isSuccess());

        assertEquals(java.util.Arrays.asList(null, null, "Quick"),
                repository.created.stream().map(WorkItem::urgentReason).toList());
    }

    private static dev.asf.projectworkflow.api.ProjectView.Iterations iterations(boolean required) {
        return new dev.asf.projectworkflow.api.ProjectView.Iterations(
                required, 2, java.math.BigDecimal.TEN, java.math.BigDecimal.TEN, 60, null);
    }

    @Test
    void refusesWhenTheRepositoriesCannotBeAskedFor() {
        sandboxes.failure = new SandboxException(Reason.UNAVAILABLE, "down");

        var response = handler.handle(new SubmitIntentCommand("api", "me", "demo", "Do it"));

        assertEquals(new RepositoriesUnavailable(), response.getResponse());
        assertTrue(repository.created.isEmpty());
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
