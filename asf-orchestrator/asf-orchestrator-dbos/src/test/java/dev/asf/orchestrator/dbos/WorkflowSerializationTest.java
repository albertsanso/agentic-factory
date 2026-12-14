package dev.asf.orchestrator.dbos;

import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.dbos.transact.json.DBOSJavaSerializer;
import java.util.List;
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
}
