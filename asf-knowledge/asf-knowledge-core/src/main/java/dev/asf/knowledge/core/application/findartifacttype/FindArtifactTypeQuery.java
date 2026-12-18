package dev.asf.knowledge.core.application.findartifacttype;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@link dev.asf.knowledge.core.domain.model.ArtifactType}, or fails if it is not published. */
public class FindArtifactTypeQuery extends DomainQuery {

    private final String type;
    private final String version;

    public FindArtifactTypeQuery(String type, String version) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.type = type;
        this.version = version;
    }

    public String type() {
        return type;
    }

    public String version() {
        return version;
    }
}
