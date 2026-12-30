package dev.asf.governance.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;

/** Read-only, for audit packs: the provenance of a change as governance composes it. */
public interface ProvenanceRecords {

    /** Empty if there is no such work item. */
    Optional<ProvenanceRecord> of(WorkItemId id);

    /**
     * {@code document} is the JSON that {@code GET /work-items/{id}/provenance} answers with, which holds no content.
     * {@code missing} names each link that should exist and does not. The other values are those of the document, each
     * null if it has none.
     */
    record ProvenanceRecord(String document, List<String> missing, String mergeCommit, String policyVersion) {

        public ProvenanceRecord {
            missing = List.copyOf(missing);
        }
    }
}
