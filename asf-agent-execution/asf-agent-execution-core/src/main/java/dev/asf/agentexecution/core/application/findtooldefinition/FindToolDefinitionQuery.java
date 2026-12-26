package dev.asf.agentexecution.core.application.findtooldefinition;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ToolDefinitionContent} with this digest, or fails if there is none. */
public class FindToolDefinitionQuery extends DomainQuery {

    private final String digest;

    public FindToolDefinitionQuery(String digest) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.digest = digest;
    }

    public String digest() {
        return digest;
    }
}
