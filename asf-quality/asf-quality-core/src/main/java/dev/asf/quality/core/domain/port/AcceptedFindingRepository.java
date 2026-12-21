package dev.asf.quality.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.model.AcceptedFinding;
import java.util.List;

/** The accepted findings, which are only ever added. */
public interface AcceptedFindingRepository {

    /** Stores it and its events; a finding that is accepted already is left alone, and tells nothing. */
    void insertIfAbsent(AcceptedFinding accepted);

    List<AcceptedFinding> findByWorkItem(WorkItemId workItemId);
}
