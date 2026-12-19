package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.RunHistoryReport;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/** Reads the runs of a work item with their model and tool calls. Without artifacts, which another context keeps. */
public interface RunHistoryReader {

    /** Oldest run first. */
    List<RunHistoryReport.Run> runsOf(WorkItemId workItemId);
}
