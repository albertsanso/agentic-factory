package dev.asf.agentexecution.core.application.recordreviewedchange;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ReviewCounts;
import dev.asf.agentexecution.core.domain.model.ReviewedChange;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.ReviewedChanges;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which version answers for a defect in a merged change. */
class RecordReviewedChangeCommandHandlerTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));

    private final List<ReviewedChange> stored = new ArrayList<>();
    private final Map<String, String> pins = new java.util.HashMap<>(Map.of(
            "coder", "1.2.0", "tester", "1.3.0", "test-writer", "1.0.0"));

    @Test
    void theRoleOfTheStageToWhichDefectsReturnAnswersForTheChange() {
        record(new CompiledWorkflow(
                "simple", "2.0.0",
                List.of(new CompiledWorkflow.Stage("specify", "analyst"),
                        new CompiledWorkflow.Stage("implement", "coder"),
                        new CompiledWorkflow.Stage("test", "tester")),
                CompiledWorkflow.Result.CHANGE, "implement"), true);

        assertEquals("coder", stored.getFirst().role());
        assertEquals("1.2.0", stored.getFirst().version().toString());
        assertEquals(true, stored.getFirst().defect());
    }

    @Test
    void forRequestedTestsThatIsTheTestWriter() {
        record(tests(), false);

        assertEquals("test-writer", stored.getFirst().role());
        assertEquals(false, stored.getFirst().defect());
    }

    @Test
    void aRepeatStoresNothingNewAndWorkWithoutAVersionForTheRoleCountsAgainstNone() {
        record(tests(), false);
        record(tests(), true);
        assertEquals(1, stored.size());

        stored.clear();
        pins.remove("test-writer");
        record(tests(), true);

        assertEquals(List.of(), stored);
    }

    private static CompiledWorkflow tests() {
        return new CompiledWorkflow(
                "tests", "1.0.0",
                List.of(new CompiledWorkflow.Stage("write", "test-writer"),
                        new CompiledWorkflow.Stage("check", "test-reviewer")));
    }

    private void record(CompiledWorkflow workflow, boolean defect) {
        var reviews = new ReviewedChanges() {
            @Override
            public void add(ReviewedChange change) {
                if (stored.stream().noneMatch(one -> one.workItemId().equals(change.workItemId()))) {
                    stored.add(change);
                }
            }

            @Override
            public Map<AgentVersionNumber, ReviewCounts> of(String role) {
                throw new UnsupportedOperationException();
            }
        };
        var pinRepository = (AgentPinRepository) Proxy.newProxyInstance(
                AgentPinRepository.class.getClassLoader(), new Class<?>[] {AgentPinRepository.class},
                (_, _, arguments) -> Optional.ofNullable(pins.get((String) arguments[1]))
                        .map(version -> new AgentPin(ID, (String) arguments[1], AgentVersionNumber.parse(version))));
        var workItems = (WorkItemApi) Proxy.newProxyInstance(
                WorkItemApi.class.getClassLoader(), new Class<?>[] {WorkItemApi.class},
                (_, _, _) -> Optional.of(new WorkItemView(
                        ID, "demo", "default", "Do it", WorkItemStatus.DONE, "test", null, List.of(), 0,
                        workflow.ref(), "ann", false)));
        var workflows = new Workflows() {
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
                return Optional.of(workflow);
            }
        };
        new RecordReviewedChangeCommandHandler(reviews, pinRepository, workItems, workflows, Clock.systemUTC())
                .handle(new RecordReviewedChangeCommand(ID, defect));
    }
}
