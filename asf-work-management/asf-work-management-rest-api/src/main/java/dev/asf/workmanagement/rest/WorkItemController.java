package dev.asf.workmanagement.rest;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.WorkItemDetails;
import dev.asf.workmanagement.core.application.findworkitem.FindWorkItemQuery;
import dev.asf.workmanagement.core.application.submitintent.SubmitIntentCommand;
import java.net.URI;
import java.util.UUID;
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
public class WorkItemController {

    private final CommandBus commands;
    private final QueryBus queries;

    public WorkItemController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping("/intents")
    public ResponseEntity<WorkItemResponse> submit(@RequestBody IntentRequest request) {
        if (isBlank(request.requester()) || isBlank(request.repository()) || isBlank(request.text())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "requester, repository and text are required");
        }
        var response = commands.push(
                new SubmitIntentCommand("api", request.requester(), request.repository(), request.text()));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, String.valueOf(response.getResponse()));
        }
        var id = (WorkItemId) response.getResponse();
        return ResponseEntity.accepted().location(URI.create("/work-items/" + id)).body(get(id.value()));
    }

    @GetMapping("/work-items/{id}")
    public WorkItemResponse get(@PathVariable UUID id) {
        DomainQueryResponse<WorkItemDetails> response = queries.push(new FindWorkItemQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var workItem = response.getResponse();
        return new WorkItemResponse(
                id,
                workItem.repository(),
                workItem.description(),
                workItem.status().name(),
                workItem.stage(),
                workItem.blockedReason());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** {@code repository} is a name from the configuration of the execution service. */
    public record IntentRequest(String requester, String repository, String text) {}

    public record WorkItemResponse(
            UUID id,
            String repository,
            String description,
            String status,
            String stage,
            String blockedReason) {}
}
