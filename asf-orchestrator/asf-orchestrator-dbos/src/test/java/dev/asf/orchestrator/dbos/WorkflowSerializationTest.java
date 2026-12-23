package dev.asf.orchestrator.dbos;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Gate;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.dbos.transact.json.DBOSJavaSerializer;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** DBOS stores the result of the step {@code findWorkflow}, and reads it back on recovery. */
class WorkflowSerializationTest {

    @Test
    void aWorkflowWithAndWithoutReworkSurvivesBeingStored() {
        var workflow = new CompiledWorkflow(
                "simple",
                "1.0.0",
                List.of(new Stage("implement", "coder"), new Stage("test", "tester", new Rework("implement", 3))));
        var serializer = DBOSJavaSerializer.INSTANCE;

        assertEquals(workflow, serializer.deserialize(serializer.serialize(workflow)));
    }

    @Test
    void aWorkflowWithAGateSurvivesBeingStored() {
        var gate = new Gate("implement", Map.of("code-owner", new RiskTier(2), "security", new RiskTier(3)));
        var workflow = new CompiledWorkflow(
                "simple",
                "1.1.0",
                List.of(new Stage("implement", "coder"), new Stage("test", "tester", new Rework("implement", 3), gate)));
        var serializer = DBOSJavaSerializer.INSTANCE;

        assertEquals(workflow, serializer.deserialize(serializer.serialize(workflow)));
    }

    @Test
    void theStageOfFeedbackSurvivesBeingStoredAndMayBeMissing() {
        var stages = List.of(new Stage("specify", "analyst"), new Stage("implement", "coder"));
        var workflow = new CompiledWorkflow("simple", "2.0.0", stages, CompiledWorkflow.Result.CHANGE, "implement");
        var serializer = DBOSJavaSerializer.INSTANCE;
        var stored = serializer.serialize(workflow);

        assertEquals(workflow, serializer.deserialize(stored));

        // As an earlier release stored it.
        var before = stored.replaceAll(",\\\\?\"feedbackTo\\\\?\":\\\\?\"implement\\\\?\"", "");
        assertEquals(false, before.contains("feedbackTo"), before);
        assertEquals(
                new CompiledWorkflow("simple", "2.0.0", stages, CompiledWorkflow.Result.CHANGE),
                serializer.deserialize(before));
    }

    /** The result of the step {@code assessRisk}. */
    @Test
    void aRiskTierSurvivesBeingStored() {
        var serializer = DBOSJavaSerializer.INSTANCE;

        assertEquals(new RiskTier(2), serializer.deserialize(serializer.serialize(new RiskTier(2))));
    }

    /** The results of the steps {@code findDelivery} and {@code awaitDelivery}. */
    @Test
    void theAnswersOfTheDeliveryStepsSurviveBeingStored() {
        var serializer = DBOSJavaSerializer.INSTANCE;

        assertEquals(true, serializer.deserialize(serializer.serialize(true)));
        assertEquals(false, serializer.deserialize(serializer.serialize(false)));
    }

    /** The arguments of the workflows that feedback starts, and the kinds that work management stores. */
    @Test
    void theArgumentsOfTheFeedbackWorkflowsSurviveBeingStored() {
        var serializer = DBOSJavaSerializer.INSTANCE;
        var arguments = List.of(
                "event", "workItem", "run", "CHECKS", "Output of check `build`:\n```\nFAILED\n```\n", true);

        assertEquals(arguments, serializer.deserialize(serializer.serialize(arguments)));
        for (var kind : dev.asf.workmanagement.api.WorkItemView.Clarification.Kind.values()) {
            assertEquals(kind, serializer.deserialize(serializer.serialize(kind)));
        }
    }

    /** The workflow of a review says what it results in, which decides how it ends. */
    @Test
    void aWorkflowOfAReviewSurvivesBeingStored() {
        var workflow = new CompiledWorkflow(
                "review",
                "1.0.0",
                List.of(new Stage("review", "pull-request-reviewer")),
                CompiledWorkflow.Result.REVIEW);
        var serializer = DBOSJavaSerializer.INSTANCE;

        assertEquals(workflow, serializer.deserialize(serializer.serialize(workflow)));
    }
}
