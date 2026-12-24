package dev.asf.execution.core.application.findconflicts;

import dev.asf.execution.core.domain.model.SandboxKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the files that a merge left in conflict, as a sorted list of paths. */
public class FindConflictsQuery extends DomainQuery {

    private final SandboxKey key;

    public FindConflictsQuery(SandboxKey key) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
    }

    public SandboxKey key() {
        return key;
    }
}
