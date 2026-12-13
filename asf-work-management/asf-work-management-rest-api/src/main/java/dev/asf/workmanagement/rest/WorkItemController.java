package dev.asf.workmanagement.rest;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.core.WorkItemService;
import java.net.URI;
import java.util.UUID;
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

    private final WorkItemService workItems;

    public WorkItemController(WorkItemService workItems) {
        this.workItems = workItems;
    }

    @PostMapping("/intents")
    public ResponseEntity<WorkItemResponse> submit(@RequestBody IntentRequest request) {
        if (isBlank(request.requester()) || isBlank(request.repository()) || isBlank(request.text())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "requester, repository and text are required");
        }
        var id = workItems.submitIntent("api", request.requester(), request.repository(), request.text());
        return ResponseEntity.accepted().location(URI.create("/work-items/" + id)).body(get(id.value()));
    }

    @GetMapping("/work-items/{id}")
    public WorkItemResponse get(@PathVariable UUID id) {
        return workItems
                .find(new WorkItemId(id))
                .map(w -> new WorkItemResponse(
                        id, w.repository(), w.description(), w.status(), w.stage(), w.blockedReason()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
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
            WorkItemStatus status,
            String stage,
            String blockedReason) {}
}
