package dev.asf.agentexecution.core.application.importchange;

import dev.asf.platform.kernel.Patch;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ImportChangeCommandHandlerTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 2));

    private final FakeArtifacts artifacts = new FakeArtifacts();

    @Test
    void storesTheImportedChangeOnceAsAChangeSetThatNoRunProduced() {
        var handler = new ImportChangeCommandHandler(new RunArtifacts(artifacts));
        var importId = new UUID(1, 1);

        handler.handle(new ImportChangeCommand(WORK_ITEM, importId, new RunChanges("abc", Patch.of("diff".getBytes()), true)));
        handler.handle(new ImportChangeCommand(WORK_ITEM, importId, new RunChanges("abc", Patch.of("diff".getBytes()), true)));

        var change = artifacts.stored.get(importId);
        assertEquals(1, artifacts.stored.size());
        assertEquals("change-set", change.type());
        assertEquals("delivery", change.stage());
        assertNull(change.runId());
        assertEquals("true", change.attributes().get("threeWay"));
        assertEquals("diff", new String(change.content()));
    }
}
