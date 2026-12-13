package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.core.TokenGrant;
import dev.asf.agentexecution.core.application.findtokengrant.FindTokenGrantQuery;
import dev.asf.agentexecution.core.application.openworkspace.OpenWorkspaceCommand;
import dev.asf.platform.kernel.RunId;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Serves {@link RunAccess} to the tool gateway. */
@RestController
public class RunAccessController {

    private final CommandBus commands;
    private final QueryBus queries;

    public RunAccessController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** The token is in the body, because URLs end up in logs. */
    @PostMapping("/run-grants")
    public ResponseEntity<RunGrant> find(@RequestBody GrantRequest request) {
        DomainQueryResponse<TokenGrant> response = queries.push(new FindTokenGrantQuery(request.token()));
        return response.isSuccess()
                ? ResponseEntity.ok(Contract.runGrant(response.getResponse()))
                : ResponseEntity.noContent().build();
    }

    @PutMapping("/runs/{id}/attempts/{attempt}/workspace")
    public ResponseEntity<Void> openWorkspace(@PathVariable UUID id, @PathVariable int attempt) {
        var opened = commands.push(new OpenWorkspaceCommand(new RunId(id), attempt)).isSuccess();
        return ResponseEntity.status(opened ? HttpStatus.NO_CONTENT : HttpStatus.CONFLICT).build();
    }

    public record GrantRequest(String token) {}
}
