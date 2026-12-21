package dev.asf.execution.core.application.readsandboxfile;

import dev.asf.execution.core.domain.model.SandboxKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The content of a file of a sandbox; fails if there is none. */
public class ReadSandboxFileQuery extends DomainQuery {

    private final SandboxKey key;
    private final String path;

    public ReadSandboxFileQuery(SandboxKey key, String path) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.path = path;
    }

    public SandboxKey key() {
        return key;
    }

    public String path() {
        return path;
    }
}
