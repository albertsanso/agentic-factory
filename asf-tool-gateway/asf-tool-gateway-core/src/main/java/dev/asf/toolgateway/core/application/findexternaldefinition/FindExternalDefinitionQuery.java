package dev.asf.toolgateway.core.application.findexternaldefinition;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ToolDefinition} of an approved external tool, or fails if there is none. */
public class FindExternalDefinitionQuery extends DomainQuery {

    private final String tool;
    private final String digest;

    public FindExternalDefinitionQuery(String tool, String digest) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.tool = tool;
        this.digest = digest;
    }

    public String tool() {
        return tool;
    }

    public String digest() {
        return digest;
    }
}
