package dev.asf.projectworkflow.api;

import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CompiledWorkflowTest {

    private static final Stage IMPLEMENT = new Stage("implement", "coder");

    @Test
    void aStageMayReturnToAnEarlierOne() {
        assertDoesNotThrow(() -> workflow(IMPLEMENT, testReturningTo("implement", 1)));
    }

    @Test
    void rejectsReworkOfAStageThatIsNotEarlier() {
        assertThrows(IllegalArgumentException.class, () -> workflow(IMPLEMENT, testReturningTo("deploy", 3)));
        assertThrows(IllegalArgumentException.class, () -> workflow(IMPLEMENT, testReturningTo("test", 3)));
        assertThrows(
                IllegalArgumentException.class,
                () -> workflow(new Stage("implement", "coder", new Rework("test", 3)), new Stage("test", "tester")));
    }

    @Test
    void rejectsALimitBelowOne() {
        assertThrows(IllegalArgumentException.class, () -> workflow(IMPLEMENT, testReturningTo("implement", 0)));
    }

    @Test
    void rejectsARepeatedStage() {
        var refused = assertThrows(
                IllegalArgumentException.class, () -> workflow(IMPLEMENT, new Stage("implement", "tester")));

        assertEquals("Stage 'implement' is declared twice", refused.getMessage());
    }

    @Test
    void returnsFeedbackToTheNamedStageOrElseTheFirst() {
        var test = new Stage("test", "tester");
        var named = new CompiledWorkflow(
                "simple", "2.0.0", List.of(IMPLEMENT, test), CompiledWorkflow.Result.CHANGE, "test");

        assertEquals(test, named.feedbackStage());
        assertEquals(IMPLEMENT, workflow(IMPLEMENT, test).feedbackStage());
        assertThrows(IllegalArgumentException.class, () -> new CompiledWorkflow(
                "simple", "2.0.0", List.of(IMPLEMENT), CompiledWorkflow.Result.CHANGE, "deploy"));
        assertThrows(IllegalArgumentException.class, () -> new CompiledWorkflow(
                "review", "1.0.0", List.of(IMPLEMENT), CompiledWorkflow.Result.REVIEW, "implement"));
    }

    private static Stage testReturningTo(String stage, int maxRounds) {
        return new Stage("test", "tester", new Rework(stage, maxRounds));
    }

    private static CompiledWorkflow workflow(Stage... stages) {
        return new CompiledWorkflow("simple", "1.0.0", List.of(stages));
    }
}
