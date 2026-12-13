package dev.asf.toolgateway.core.application.mayusetool;

import dev.asf.agentexecution.api.RunGrant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with whether the role of the run may use the tool. */
public class MayUseToolQuery extends DomainQuery {

    private final RunGrant grant;
    private final String tool;

    public MayUseToolQuery(RunGrant grant, String tool) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.grant = grant;
        this.tool = tool;
    }

    public RunGrant grant() {
        return grant;
    }

    public String tool() {
        return tool;
    }
}
