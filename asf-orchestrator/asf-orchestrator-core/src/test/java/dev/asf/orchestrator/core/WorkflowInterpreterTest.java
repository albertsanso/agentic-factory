package dev.asf.orchestrator.core;

import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkflowInterpreterTest {

    private static final Stage IMPLEMENT = new Stage("implement", "coder");
    private static final Stage TEST = new Stage("test", "tester", new Rework("implement", 3));

    private final WorkflowInterpreter interpreter =
            new WorkflowInterpreter(new CompiledWorkflow("simple", "1.0.0", List.of(IMPLEMENT, TEST)));

    @Test
    void startsWithTheFirstStage() {
        assertEquals(new Action.StartStage(IMPLEMENT), interpreter.next(new Trigger.Started()));
    }

    @Test
    void startsARequestedStageWithItsAgentRole() {
        assertEquals(new Action.StartStage(TEST), interpreter.next(new Trigger.StageRequested("test")));
    }

    @Test
    void movesToTheNextStage() {
        assertEquals(new Action.StartStage(TEST), interpreter.next(new Trigger.StageSucceeded("implement")));
    }

    @Test
    void completesAfterTheLastStage() {
        assertEquals(new Action.Complete(), interpreter.next(new Trigger.StageSucceeded("test")));
    }

    @Test
    void blocksWhenAStageFails() {
        assertEquals(
                new Action.Block("Stage 'test' failed: red build"),
                interpreter.next(new Trigger.StageFailed("test", "red build")));
    }

    @Test
    void returnsToTheEarlierStageWhileRoundsAreLeft() {
        for (int used = 0; used < 3; used++) {
            assertEquals(
                    new Action.Rework(IMPLEMENT),
                    interpreter.next(new Trigger.DefectsFound("test", "off by one", used)));
        }
    }

    @Test
    void blocksWithTheFindingsWhenTheRoundsAreUsedUp() {
        assertEquals(
                new Action.Block("Stage 'test' still found defects after 3 rework rounds:\n\noff by one"),
                interpreter.next(new Trigger.DefectsFound("test", "off by one", 3)));
    }

    @Test
    void blocksWithTheFindingsInAStageThatHasNothingToReturnTo() {
        assertEquals(
                new Action.Block("Stage 'implement' found defects:\n\nno tests"),
                interpreter.next(new Trigger.DefectsFound("implement", "no tests", 0)));
    }

    @Test
    void rejectsAnUnknownStage() {
        assertThrows(
                IllegalArgumentException.class, () -> interpreter.next(new Trigger.StageSucceeded("deploy")));
    }
}
