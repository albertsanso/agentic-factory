package dev.asf.agentexecution.rest;

import org.springframework.http.MediaType;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.core.StartingMerge;
import dev.asf.agentexecution.core.TokenGrant;
import dev.asf.agentexecution.core.application.findstartingmerge.FindStartingMergeQuery;
import dev.asf.agentexecution.core.application.findtokengrant.FindTokenGrantQuery;
import dev.asf.agentexecution.core.application.findstartingchange.FindStartingChangeQuery;
import dev.asf.agentexecution.core.application.openworkspace.OpenWorkspaceCommand;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.platform.kernel.RunId;
import java.util.Arrays;
import java.util.Optional;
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

    /**
     * The changes that the attempt starts from, for the tool gateway to open the sandbox with. The token must be the
     * live one of this attempt of this run; another attempt's changes cannot be asked for. The body is the patch as
     * raw bytes, which may be empty; what it applies to is in {@code X-Base-Commit} and {@code X-Three-Way}.
     */
    @PostMapping("/runs/{id}/attempts/{attempt}/start")
    public ResponseEntity<byte[]> startingChange(
            @PathVariable UUID id, @PathVariable int attempt, @RequestBody GrantRequest request) {
        DomainQueryResponse<Optional<RunChanges>> response =
                queries.push(new FindStartingChangeQuery(request.token(), new RunId(id), attempt));
        if (!response.isSuccess()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        return response.getResponse()
                .map(changes -> ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .header("X-Base-Commit", changes.baseCommit())
                        .header("X-Three-Way", Boolean.toString(changes.threeWay()))
                        .body(changes.patch().bytes()))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /**
     * What is merged into the starting changes of an attempt that resolves a conflict, with the same token as those. The
     * body holds two patches, one after the other: the common ancestor, whose length is in {@code X-Ancestor-Length}, and
     * the change to merge. 204 if nothing is merged.
     */
    @PostMapping("/runs/{id}/attempts/{attempt}/start/merge")
    public ResponseEntity<byte[]> startingMerge(
            @PathVariable UUID id, @PathVariable int attempt, @RequestBody GrantRequest request) {
        DomainQueryResponse<Optional<StartingMerge>> response =
                queries.push(new FindStartingMergeQuery(request.token(), new RunId(id), attempt));
        if (!response.isSuccess()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        return response.getResponse()
                .map(merge -> {
                    var ancestor = merge.ancestor().bytes();
                    var theirs = merge.theirs().bytes();
                    var body = Arrays.copyOf(ancestor, Math.addExact(ancestor.length, theirs.length));
                    System.arraycopy(theirs, 0, body, ancestor.length, theirs.length);
                    return ResponseEntity.ok()
                            .contentType(MediaType.APPLICATION_OCTET_STREAM)
                            .header("X-Ancestor-Length", Integer.toString(ancestor.length))
                            .body(body);
                })
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    public record GrantRequest(String token) {}
}
