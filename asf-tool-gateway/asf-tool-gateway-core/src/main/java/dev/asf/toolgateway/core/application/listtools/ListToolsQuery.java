package dev.asf.toolgateway.core.application.listtools;

import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@link ToolDefinition} of every tool, whatever a run may use. */
public class ListToolsQuery extends DomainQuery {

    public ListToolsQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
