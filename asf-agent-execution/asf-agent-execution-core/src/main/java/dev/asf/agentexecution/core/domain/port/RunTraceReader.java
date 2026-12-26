package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.RunRecords;
import dev.asf.platform.kernel.RunId;

public interface RunTraceReader {

    /** Reads each source once. Only for a run that exists. */
    RunRecords read(RunId runId);
}
