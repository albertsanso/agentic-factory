package dev.asf.operations.rest;

import dev.asf.operations.core.RunbookDetails;
import dev.asf.operations.core.RunbookRejection;
import dev.asf.operations.core.application.approverunbook.ApproveRunbookCommand;
import dev.asf.operations.core.application.findrunbooks.FindRunbooksQuery;
import java.security.Principal;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class RunbookController {

    private final CommandBus commands;
    private final QueryBus queries;

    public RunbookController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/runbooks")
    public RunbooksResponse all(Principal user) {
        DomainQueryResponse<List<RunbookDetails>> response = queries.push(new FindRunbooksQuery(user.getName()));
        return new RunbooksResponse(response.getResponse());
    }

    @PostMapping("/runbooks/{name}/{version}/approvals")
    public ResponseEntity<Void> approve(
            @PathVariable String name,
            @PathVariable String version,
            @RequestBody ApprovalRequest request,
            Principal user) {
        var response = commands.push(
                new ApproveRunbookCommand(user.getName(), name, version, request.digest(), request.reason()));
        if (!response.isSuccess()) {
            var refused = (RunbookRejection) response.getResponse();
            var status = switch (refused.kind()) {
                case NOT_ALLOWED -> HttpStatus.FORBIDDEN;
                case UNKNOWN -> HttpStatus.NOT_FOUND;
                case INCOMPLETE -> HttpStatus.BAD_REQUEST;
                case CHANGED -> HttpStatus.CONFLICT;
            };
            throw new ResponseStatusException(status, refused.message());
        }
        return ResponseEntity.noContent().build();
    }

    public record ApprovalRequest(String digest, String reason) {}

    public record RunbooksResponse(List<RunbookDetails> runbooks) {}
}
