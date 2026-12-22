package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.RecordedContextPack;
import dev.asf.agentexecution.core.domain.model.ContextPack;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

public interface ContextPackRepository {

    /** Does nothing if the attempt already has a record. */
    void add(ContextPack pack);

    /** In the order in which the runs were requested, and their attempts. */
    List<RecordedContextPack> ofWorkItem(WorkItemId workItemId);
}
