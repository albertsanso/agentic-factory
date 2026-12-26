package dev.asf.knowledge.core.application.findrunartifacts;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@link dev.asf.knowledge.core.ArtifactDetails} of every artifact that names a run, oldest first. */
public class FindRunArtifactsQuery extends DomainQuery {

    private final RunId runId;

    public FindRunArtifactsQuery(RunId runId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
    }

    public RunId runId() {
        return runId;
    }
}
