package dev.asf.execution.core.application.findsandboxchanges;

import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.SandboxKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with {@link Changes}, or fails if the sandbox no longer exists. */
public class FindSandboxChangesQuery extends DomainQuery {

    private final SandboxKey key;

    public FindSandboxChangesQuery(SandboxKey key) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
    }

    public SandboxKey key() {
        return key;
    }
}
