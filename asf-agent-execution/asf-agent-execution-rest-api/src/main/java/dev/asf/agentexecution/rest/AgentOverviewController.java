package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.AgentDecision;
import dev.asf.agentexecution.core.CanaryComparison;
import dev.asf.agentexecution.core.RoleDetails;
import dev.asf.agentexecution.core.VersionInUse;
import dev.asf.agentexecution.core.application.findagentdecisions.FindAgentDecisionsQuery;
import dev.asf.agentexecution.core.application.findagentrole.FindAgentRoleQuery;
import dev.asf.agentexecution.core.application.findcanarycomparison.FindCanaryComparisonQuery;
import dev.asf.agentexecution.core.application.findversionsinuse.FindVersionsInUseQuery;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** How the versions of agents do, and which of them wait for a decision. For operators and auditors. */
@RestController
public class AgentOverviewController {

    private final QueryBus queries;

    public AgentOverviewController(QueryBus queries) {
        this.queries = queries;
    }

    /** The released version of each role and the one of its canary, with score and cost. */
    @GetMapping("/agent-versions")
    public List<VersionInUse> inUse() {
        DomainQueryResponse<List<VersionInUse>> response = queries.push(new FindVersionsInUseQuery());
        return response.getResponse();
    }

    /** Every version of a role, without prompts, and what the caller may do with each. */
    @GetMapping("/agents/{role}")
    public RoleDetails role(@PathVariable String role, Principal caller) {
        DomainQueryResponse<RoleDetails> response = queries.push(new FindAgentRoleQuery(role, caller.getName()));
        return found(response);
    }

    @GetMapping("/agents/{role}/canaries/{id}/comparison")
    public CanaryComparison comparison(@PathVariable String role, @PathVariable UUID id) {
        DomainQueryResponse<CanaryComparison> response = queries.push(new FindCanaryComparisonQuery(role, id));
        return found(response);
    }

    /** For operators only: an auditor decides nothing. */
    @GetMapping("/agent-decisions")
    public List<AgentDecision> decisions(Principal caller) {
        DomainQueryResponse<List<AgentDecision>> response =
                queries.push(new FindAgentDecisionsQuery(caller.getName()));
        return response.getResponse();
    }

    private static <T> T found(DomainQueryResponse<T> response) {
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse();
    }
}
