package dev.asf.workmanagement.core.application.findworkitemprogress;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Exit;
import dev.asf.projectworkflow.api.CompiledWorkflow.Gate;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.WorkItemKind;
import dev.asf.workmanagement.core.WorkItemProgress;
import dev.asf.workmanagement.core.domain.model.Clarification;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FindWorkItemProgressQueryHandlerTest {

    private static final RunId FIRST = new RunId(new UUID(0, 1));
    private static final RunId SECOND = new RunId(new UUID(0, 2));
    private static final RunId THIRD = new RunId(new UUID(0, 3));
    private static final CompiledWorkflow SIMPLE = new CompiledWorkflow(
            "simple",
            "1.2.0",
            List.of(
                    new Stage("implement", "coder"),
                    new Stage("test", "tester", new Rework("implement", 3)),
                    new Stage(
                            "security",
                            "security",
                            new Rework("implement", 3),
                            new Gate(
                                    "implement",
                                    Map.of("security", new RiskTier(3), "code-owner", new RiskTier(2))))));
    private static final CompiledWorkflow TESTS = new CompiledWorkflow(
            "tests",
            "1.0.0",
            List.of(
                    new Stage("write", "test-writer"),
                    new Stage(
                            "judge",
                            "test-reviewer",
                            new Rework("write", 3),
                            null,
                            new Exit(Set.of(QualityCheck.TEST_ONLY), Severity.HIGH, null))));

    private final Intent intent = Intent.createNew("api", "ann", "demo", "Do it", Instant.EPOCH);
    private WorkItem workItem = WorkItem.createNew(intent, "default", SIMPLE.ref());

    @Test
    void nothingIsDoneBeforeTheFirstStage() {
        assertEquals("implement UPCOMING, test UPCOMING, security UPCOMING", stages());
        assertEquals("ann", progress().workItem().requester());
        assertEquals(Instant.EPOCH, progress().receivedAt());
        assertEquals(WorkItemKind.CHANGE, progress().kind());
    }

    @Test
    void theStagesBeforeTheCurrentOneAreDone() {
        workItem.enterStage("implement", FIRST, null);
        assertEquals("implement CURRENT, test UPCOMING, security UPCOMING", stages());

        workItem.enterStage("test", SECOND, FIRST);
        assertEquals("implement DONE, test CURRENT, security UPCOMING", stages());

        workItem.block(SECOND, "red");
        assertEquals("implement DONE, test CURRENT, security UPCOMING", stages());
    }

    @Test
    void afterAReturnTheLaterStagesAreUpcomingAgain() {
        workItem.enterStage("implement", FIRST, null);
        workItem.enterStage("test", SECOND, FIRST);

        workItem.rework("implement", THIRD, SECOND);

        assertEquals("implement CURRENT, test UPCOMING, security UPCOMING", stages());
        assertEquals(1, progress().workItem().reworkRounds());
    }

    @Test
    void theStageWhoseGateWaitsIsTheCurrentOne() {
        atTheEnd();
        workItem.awaitApproval(FIRST);

        assertEquals("implement DONE, test DONE, security CURRENT", stages());
    }

    @Test
    void theApproversOfAGateHaveTheTierFromWhichTheyAreNeeded() {
        var stages = progress().stages();

        assertTrue(stages.getFirst().approvers().isEmpty());
        assertEquals(
                Map.of("code-owner", new RiskTier(2), "security", new RiskTier(3)), stages.getLast().approvers());
    }

    @Test
    void everythingIsDoneInDeliveryInReviewAndAfterwards() {
        var all = "implement DONE, test DONE, security DONE";
        atTheEnd();
        workItem.awaitDelivery(FIRST);
        assertEquals(all, stages());
        workItem.block(FIRST, "GitHub refused the push");
        assertEquals(all, stages());
        workItem.retry("ann");
        workItem.inReview(FIRST);
        assertEquals(all, stages());
        workItem.pause("ann");
        assertEquals(all, stages());
        workItem.merged();
        assertEquals(all, stages());
    }

    @Test
    void aCancelledWorkItemKeepsTheStageItHadReached() {
        workItem.enterStage("implement", FIRST, null);
        workItem.enterStage("test", SECOND, FIRST);
        workItem.cancel("ann");

        assertEquals("implement DONE, test CURRENT, security UPCOMING", stages());
        assertTrue(progress().actions().isEmpty());
    }

    @Test
    void anAnswerStaysReadable() {
        workItem.enterStage("implement", FIRST, null);
        workItem.block(FIRST, "Which service?");
        workItem.answer("Payments", "ann");

        assertEquals(
                List.of(new Clarification("implement", "Which service?", "Payments")),
                progress().workItem().clarifications());
    }

    @Test
    void theKindFollowsFromWhatWasAskedFor() {
        workItem = WorkItem.createReview(intent, "default", SIMPLE.ref(), 7, "https://example.test/pull/7");
        assertEquals(WorkItemKind.REVIEW, progress().kind());
        workItem = WorkItem.createNew(intent, "default", TESTS.ref());
        assertEquals(WorkItemKind.TESTS, progress().kind());
    }

    @Test
    void aVersionThatIsNotKnownHasNoStages() {
        workItem = WorkItem.createNew(intent, "default", new WorkflowRef("other", "1.0.0"));

        assertTrue(progress().stages().isEmpty());
        assertFalse(progress().actions().isEmpty());
    }

    private void atTheEnd() {
        workItem.enterStage("security", FIRST, null);
    }

    private String stages() {
        return String.join(
                ", ", progress().stages().stream().map(s -> s.stage() + " " + s.state()).toList());
    }

    private WorkItemProgress progress() {
        return new FindWorkItemProgressQueryHandler(new One(), workflows())
                .handle(new FindWorkItemProgressQuery(workItem.id()))
                .getResponse();
    }

    private static Workflows workflows() {
        return new Workflows() {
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
        };
    }

    private class One implements WorkItemRepository {

        @Override
        public void create(Intent created, WorkItem item) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void create(Intent created, WorkItem item, Runnable alongside) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<WorkItem> find(WorkItemId id) {
            return Optional.of(workItem);
        }

        @Override
        public Optional<String> findRequester(UUID intentId) {
            return Optional.of(intent.requester());
        }

        @Override
        public boolean update(WorkItemId id, Consumer<WorkItem> change) {
            throw new UnsupportedOperationException();
        }
    }
}
