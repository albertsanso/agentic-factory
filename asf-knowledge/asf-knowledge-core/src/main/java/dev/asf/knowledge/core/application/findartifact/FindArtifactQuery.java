package dev.asf.knowledge.core.application.findartifact;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@link dev.asf.knowledge.core.StoredArtifact}, or fails if there is none. */
public class FindArtifactQuery extends DomainQuery {

    private final UUID artifactId;

    public FindArtifactQuery(UUID artifactId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.artifactId = artifactId;
    }

    public UUID artifactId() {
        return artifactId;
    }
}
