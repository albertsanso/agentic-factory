package dev.asf.projectworkflow.core.application.findprojectdraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ProjectDraft} with this key, or fails if there is none. */
public class FindProjectDraftQuery extends DomainQuery {

    private final String key;

    public FindProjectDraftQuery(String key) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
    }

    public String key() {
        return key;
    }
}
