package dev.asf.workmanagement.core.application.findsimilarwork;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Exit;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.IntentRejection.RepositoriesUnavailable;
import dev.asf.workmanagement.core.IntentRejection.UnknownRepository;
import dev.asf.workmanagement.core.OpenWork;
import dev.asf.workmanagement.core.application.FakeProjects;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FindSimilarWorkQueryHandlerTest {

    private static final String TEXT = "Validate the IBAN checksum";
    private static final CompiledWorkflow SIMPLE =
            new CompiledWorkflow("simple", "1.2.0", List.of(new Stage("implement", "coder")));
    private static final CompiledWorkflow TESTS = new CompiledWorkflow(
            "tests",
            "1.0.0",
            List.of(
                    new Stage("write", "test-writer"),
                    new Stage(
                            "judge", "test-reviewer", new Rework("write", 3), null,
                            new Exit(Set.of(QualityCheck.TEST_ONLY), Severity.HIGH, null))));

    private final FakeProjects projects = new FakeProjects();
    private final List<OpenWork> open = new ArrayList<>();
    private Optional<Set<String>> askedProjects;
    private SandboxException failure;

    @Test
    void pointsOutOpenWorkThatAsksForTheSame() {
        var same = work(TEXT, SIMPLE.ref());
        work("Sort the list of payments by date", SIMPLE.ref());

        assertEquals(List.of(same), found("demo"));
    }

    @Test
    void leavesOutRequestsForTests() {
        work(TEXT, TESTS.ref());
        var unknownWorkflow = work(TEXT, new WorkflowRef("removed", "1.0.0"));

        assertEquals(List.of(unknownWorkflow), found("demo"));
    }

    @Test
    void readsOnlyWorkOfProjectsThatTheCallerHasAccessTo() {
        found("demo");
        assertEquals(Optional.of(Set.of("default", "mine")), askedProjects);

        projects.access = new ProjectAccess(true, Set.of());
        found("demo");
        assertEquals(Optional.empty(), askedProjects);
    }

    @Test
    void refusesARepositoryLikeASubmissionDoes() {
        work(TEXT, SIMPLE.ref());
        assertEquals(new UnknownRepository("missing"), refused("missing"));

        projects.ofRepositories.put("demo", "theirs");
        assertEquals(new UnknownRepository("demo"), refused("demo"));

        failure = new SandboxException(Reason.UNAVAILABLE, "down");
        assertEquals(new RepositoriesUnavailable(), refused("demo"));
    }

    private OpenWork work(String text, WorkflowRef workflow) {
        var work = new OpenWork(
                new WorkItemId(UUID.randomUUID()), text, text, WorkItemStatus.IN_PROGRESS, "implement", workflow, "ann",
                Instant.EPOCH);
        open.add(work);
        return work;
    }

    private Object found(String repository) {
        var response = handler().handle(new FindSimilarWorkQuery("me", repository, TEXT));
        assertTrue(response.isSuccess());
        return response.getResponse();
    }

    private Object refused(String repository) {
        var response = handler().handle(new FindSimilarWorkQuery("me", repository, TEXT));
        assertFalse(response.isSuccess());
        return response.getResponse();
    }

    private FindSimilarWorkQueryHandler handler() {
        return new FindSimilarWorkQueryHandler(
                (_, asked) -> {
                    askedProjects = asked;
                    return open;
                },
                new Sandboxes(),
                projects,
                new KnownWorkflows());
    }

    private static class KnownWorkflows implements Workflows {

        @Override
        public CompiledWorkflow current() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CompiledWorkflow> current(WorkKind kind) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CompiledWorkflow> find(WorkflowRef ref) {
            return List.of(SIMPLE, TESTS).stream()
                    .filter(workflow -> workflow.ref().equals(ref))
                    .findFirst();
        }
    }

    private class Sandboxes implements SandboxApi {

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
        public List<EgressRequest> egress(SandboxId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void destroy(SandboxId id) {
            throw new UnsupportedOperationException();
        }
    }
}
