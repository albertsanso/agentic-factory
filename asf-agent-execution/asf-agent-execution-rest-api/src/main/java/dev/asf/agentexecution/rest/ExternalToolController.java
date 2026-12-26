package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.ExternalToolDefinition;
import dev.asf.agentexecution.api.ToolServerObservation;
import dev.asf.agentexecution.core.ExternalToolList;
import dev.asf.agentexecution.core.ExternalToolRejection;
import dev.asf.agentexecution.core.application.approveexternaltool.ApproveExternalToolCommand;
import dev.asf.agentexecution.core.application.findexternaltools.FindExternalToolsQuery;
import dev.asf.agentexecution.core.application.findtooldefinition.FindToolDefinitionQuery;
import dev.asf.agentexecution.core.application.observetoolserver.ObserveToolServerCommand;
import dev.asf.agentexecution.core.application.withdrawexternaltool.WithdrawExternalToolCommand;
import dev.asf.agentexecution.core.domain.model.ToolDefinitionContent;
import java.security.Principal;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Tools of external servers: people read, approve and withdraw them; the tool gateway reports what it sees. */
@RestController
public class ExternalToolController {

    private final CommandBus commands;
    private final QueryBus queries;

    public ExternalToolController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    public record ApprovalRequest(String digest, Boolean readOnly, String reason) {}

    public record WithdrawalRequest(String reason) {}

    @GetMapping("/external-tools")
    public ExternalToolList tools() {
        DomainQueryResponse<ExternalToolList> response = queries.push(new FindExternalToolsQuery());
        return response.getResponse();
    }

    @PostMapping("/external-tools/{name}/approvals")
    public ResponseEntity<Void> approve(
            @PathVariable String name, @RequestBody ApprovalRequest request, Principal caller) {
        if (request.digest() == null || request.reason() == null || !Boolean.TRUE.equals(request.readOnly())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "An approval needs the 'digest' of what was read, 'readOnly': true and a 'reason'");
        }
        return answer(commands.push(new ApproveExternalToolCommand(
                name, request.digest(), true, request.reason(),
                caller.getName())));
    }

    @PostMapping("/external-tools/{name}/withdrawals")
    public ResponseEntity<Void> withdraw(
            @PathVariable String name, @RequestBody WithdrawalRequest request, Principal caller) {
        if (request.reason() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A withdrawal needs a 'reason'");
        }
        return answer(commands.push(new WithdrawExternalToolCommand(name, request.reason(), caller.getName())));
    }

    /** For the tool gateway. 400 for a server or tool that is not configured. */
    @PutMapping("/tool-servers/{server}/observation")
    public ResponseEntity<Void> observe(
            @PathVariable String server, @RequestBody ToolServerObservation observation) {
        var response = commands.push(new ObserveToolServerCommand(
                server,
                observation.tools().stream()
                        .map(tool -> new ObserveToolServerCommand.SeenTool(
                                tool.name(), tool.description(), tool.inputSchema(), tool.readOnlyHint()))
                        .toList(),
                observation.problem()));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, (String) response.getResponse());
        }
        return ResponseEntity.noContent().build();
    }

    /** For the tool gateway. */
    @GetMapping("/external-tool-definitions/{digest}")
    public ExternalToolDefinition definition(@PathVariable String digest) {
        DomainQueryResponse<ToolDefinitionContent> response = queries.push(new FindToolDefinitionQuery(digest));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var found = response.getResponse();
        return new ExternalToolDefinition(
                found.name(), found.description(), found.inputSchema(), found.readOnlyHint());
    }

    private static ResponseEntity<Void> answer(DomainCommandResponse response) {
        if (!response.isSuccess()) {
            var rejection = (ExternalToolRejection) response.getResponse();
            throw new ResponseStatusException(
                    switch (rejection.kind()) {
                        case NOT_ALLOWED -> HttpStatus.FORBIDDEN;
                        case INCOMPLETE -> HttpStatus.BAD_REQUEST;
                        case UNKNOWN_TOOL -> HttpStatus.NOT_FOUND;
                        case REFUSED -> HttpStatus.CONFLICT;
                    },
                    rejection.message());
        }
        return ResponseEntity.noContent().build();
    }
}
