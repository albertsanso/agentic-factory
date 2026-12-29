package dev.asf.orchestrator.dbos;

import dev.asf.governance.api.GateApi;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.Severity;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Gate;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.dbos.transact.json.DBOSJavaSerializer;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    void aWorkflowWithTasksAndTheArgumentsOfItsWorkflowsSurviveBeingStored() {
        var workflow = new CompiledWorkflow(
                "planned",
                "1.0.0",
                List.of(new Stage("implement", "coder", null, null, null, new CompiledWorkflow.Tasks(3))));
        var serializer = DBOSJavaSerializer.INSTANCE;

        assertEquals(workflow, serializer.deserialize(serializer.serialize(workflow)));

        // As an earlier release stored a stage.
        var stored = serializer.serialize(new CompiledWorkflow("simple", "1.0.0", List.of(new Stage("a", "coder"))));
        var before = stored.replaceAll(",\\\\?\"tasks\\\\?\":null", "");
        assertEquals(false, before.contains("tasks"), before);
        assertEquals(serializer.deserialize(stored), serializer.deserialize(before));

        // The arguments of taskConflicted, as DBOS stores those of a workflow.
        var arguments = new Object[] {"event", null, new String[] {"a b.txt", "ü"}};
        var read = (Object[]) serializer.deserialize(serializer.serialize(arguments));
        org.junit.jupiter.api.Assertions.assertArrayEquals((String[]) arguments[2], (String[]) read[2]);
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

    @Test
    void aWorkflowWithSignaturesSurvivesBeingStoredAndIsReadWithoutThem() {
        var stages = List.of(new Stage("implement", "coder", null,
                new Gate("implement", Map.of("code-owner", new RiskTier(0)), true)));
        var workflow = new CompiledWorkflow(
                "regulated",
                "1.0.0",
                stages,
                CompiledWorkflow.Result.CHANGE,
                null,
                new CompiledWorkflow.Iterations(true, List.of("product-owner"), List.of("product-owner"), true));
        var serializer = DBOSJavaSerializer.INSTANCE;
        var stored = serializer.serialize(workflow);

        assertEquals(workflow, serializer.deserialize(stored));

        // As an earlier release stored it.
        var before = stored.replaceAll(",\\\\?\"signature\\\\?\":true", "");
        assertEquals(false, before.contains("signature"), before);
        var read = (CompiledWorkflow) serializer.deserialize(before);
        assertEquals(false, read.stages().getFirst().gate().signature());
        assertEquals(false, read.iterations().signature());
    }

    /** The result of the step {@code assessRisk}. */
    @Test
    void anAssessmentSurvivesBeingStored() {
        var serializer = DBOSJavaSerializer.INSTANCE;

        for (var roles : List.of(List.<String>of(), List.of("code-owner"), List.of("code-owner", "security"))) {
            var assessment = new GateApi.Assessment(new RiskTier(2), roles);

            assertEquals(assessment, serializer.deserialize(serializer.serialize(assessment)));
        }
    }

    /** A recovered workflow must recognise it, or it would end in an error instead of blocking the work item. */
    @Test
    void aMissingDecisionSurvivesBeingStored() {
        var serializer = DBOSJavaSerializer.INSTANCE;

        var read = serializer.deserializeThrowable(
                serializer.serializeThrowable(new NoDecisionException("No policy version is active")));

        assertEquals(NoDecisionException.class, read.getClass());
        assertEquals("No policy version is active", read.getMessage());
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

    @Test
    void aWorkflowWithExitCriteriaSurvivesBeingStored() {
        var serializer = DBOSJavaSerializer.INSTANCE;
        var all = QualityCheck.values();

        for (int count = 0; count <= all.length; count++) {
            var exit = new CompiledWorkflow.Exit(
                    Set.of(Arrays.copyOf(all, count)), Severity.HIGH, null);
            var workflow = new CompiledWorkflow(
                    "simple",
                    "1.2.0",
                    List.of(new Stage("implement", "coder"),
                            new Stage("test", "tester", new Rework("implement", 3), null, exit)));
            var stored = serializer.serialize(workflow);

            assertEquals(workflow, serializer.deserialize(stored), stored);
        }
    }
}
