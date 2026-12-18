package dev.asf.agentexecution.core.application.importchange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ImportChangeCommandHandlerTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 2));

    private final FakeArtifacts artifacts = new FakeArtifacts();
    private final AtomicInteger imported = new AtomicInteger();
    private final RunRepository repository = (RunRepository) Proxy.newProxyInstance(
            RunRepository.class.getClassLoader(), new Class<?>[] {RunRepository.class}, (_, method, _) -> {
                if (method.getName().equals("importChange")) {
                    imported.incrementAndGet();
                }
                return null;
            });

    @Test
    void storesTheImportedChangeAsAChangeSetThatNoRunProducedAndStillImportsIt() {
        var handler = new ImportChangeCommandHandler(repository, new RunArtifacts(artifacts));
        var importId = new UUID(1, 1);

        handler.handle(new ImportChangeCommand(WORK_ITEM, importId, new RunChanges("abc", "diff", true)));
        handler.handle(new ImportChangeCommand(WORK_ITEM, importId, new RunChanges("abc", "diff", true)));

        var change = artifacts.stored.get(importId);
        assertEquals(1, artifacts.stored.size());
        assertEquals("change-set", change.type());
        assertEquals("delivery", change.stage());
        assertNull(change.runId());
        assertEquals("true", change.attributes().get("threeWay"));
        assertEquals(2, imported.get());
    }
}
