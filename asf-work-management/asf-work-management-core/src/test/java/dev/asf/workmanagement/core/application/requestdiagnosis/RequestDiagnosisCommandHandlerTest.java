package dev.asf.workmanagement.core.application.requestdiagnosis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.Diagnosability;
import dev.asf.changedelivery.api.Diagnosability.Kind;
import dev.asf.changedelivery.api.DiagnosisOpening;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.DiagnosisRejection;
import dev.asf.workmanagement.core.application.FakeProjects;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

class RequestDiagnosisCommandHandlerTest {

    private final List<WorkItem> created = new ArrayList<>();
    private final List<String> requesters = new ArrayList<>();
    private final FakeProjects projects = new FakeProjects();
    private Diagnosability diagnosability = new Diagnosability.Diagnosable("https://example.test/pull/7", "c1");
    private Optional<WorkItemId> other = Optional.empty();
    private boolean available = true;

    @Test
    void aRequestCreatesAWorkItemForTheCommitOfThatMoment() {
        var response = handle(RequestDiagnosisCommand.ofPullRequest("api", "me", "demo", 7));

        assertTrue(response.isSuccess());
        var item = created.getFirst();
        assertEquals("c1", item.diagnosisCommit());
        assertEquals(7, item.reviewNumber());
        assertEquals(new WorkflowRef("diagnosis", "1.0.0"), item.workflow());
    }

    @Test
    void aRefusalCreatesNothing() {
        Stream.of(Kind.values()).forEach(kind -> {
            diagnosability = new Diagnosability.Refused(kind, "because " + kind);

            var rejection = handle(RequestDiagnosisCommand.ofPullRequest("api", "me", "demo", 7)).getResponse();

            assertEquals(
                    kind == Kind.NOT_CONFIGURED || kind == Kind.NOT_FOUND
                            ? new DiagnosisRejection.Invalid("because " + kind)
                            : new DiagnosisRejection.Refused("because " + kind),
                    rejection);
        });
        diagnosability = new Diagnosability.Unavailable();
        assertEquals(
                new DiagnosisRejection.Unavailable(),
                handle(RequestDiagnosisCommand.ofPullRequest("api", "me", "demo", 7)).getResponse());
        available = false;
        assertTrue(handle(RequestDiagnosisCommand.ofPullRequest("api", "me", "demo", 7)).getResponse()
                instanceof DiagnosisRejection.Refused);
        assertTrue(created.isEmpty());
    }

    @Test
    void aRepositoryOfAnotherProjectLooksLikeAnUnknownOne() {
        projects.ofRepositories.put("demo", "theirs");

        assertEquals(
                new DiagnosisRejection.Invalid("The repository 'demo' is not configured for pull requests."),
                handle(RequestDiagnosisCommand.ofPullRequest("api", "me", "demo", 7)).getResponse());
        assertTrue(created.isEmpty());
    }

    @Test
    void aRepeatedEventOfABrokenBranchCreatesOneWorkItemInTheNameOfTheFactory() {
        var id = new WorkItemId(UUID.randomUUID());
        var command = RequestDiagnosisCommand.ofBranch(id, "demo", "main", "c2", "c1");

        assertEquals(id, handle(command).getResponse());
        assertEquals(id, handle(command).getResponse());

        assertEquals(1, created.size());
        assertEquals(List.of("factory"), requesters);
    }

    @Test
    void aBranchThatIsDiagnosedAlreadyGetsNoSecondWorkItem() {
        var first = new WorkItemId(UUID.randomUUID());
        other = Optional.of(first);

        var response = handle(
                RequestDiagnosisCommand.ofBranch(new WorkItemId(UUID.randomUUID()), "demo", "main", "c3", null));

        assertTrue(response.isSuccess());
        assertEquals(first, response.getResponse());
        assertTrue(created.isEmpty());
    }

    private DomainCommandResponse handle(RequestDiagnosisCommand command) {
        var delivery = (ChangeDeliveryApi) Proxy.newProxyInstance(
                ChangeDeliveryApi.class.getClassLoader(), new Class<?>[] {ChangeDeliveryApi.class},
                (_, method, arguments) -> switch (method.getName()) {
                    case "diagnosability" -> diagnosability;
                    case "openDiagnosis" -> {
                        assertTrue(arguments[0] instanceof DiagnosisOpening);
                        yield other;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        Workflows workflows = new Workflows() {
            @Override
            public Optional<CompiledWorkflow> current(WorkKind kind) {
                return available
                        ? Optional.of(new CompiledWorkflow(
                                "diagnosis", "1.0.0", List.of(new CompiledWorkflow.Stage("diagnose", "build-analyst")),
                                CompiledWorkflow.Result.DIAGNOSIS))
                        : Optional.empty();
            }

            @Override
            public CompiledWorkflow current() {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<CompiledWorkflow> find(WorkflowRef ref) {
                throw new UnsupportedOperationException();
            }
        };
        return new RequestDiagnosisCommandHandler(new Repository(), delivery, projects, workflows, Clock.systemUTC())
                .handle(command);
    }

    private class Repository implements WorkItemRepository {

        @Override
        public void create(Intent intent, WorkItem workItem) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void create(Intent intent, WorkItem workItem, Runnable alongside) {
            alongside.run();
            created.add(workItem);
            requesters.add(intent.requester());
        }

        @Override
        public Optional<WorkItem> find(WorkItemId id) {
            return created.stream().filter(item -> item.id().equals(id)).findFirst();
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
}
