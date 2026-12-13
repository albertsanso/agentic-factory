package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.platform.kernel.RunId;
import java.util.UUID;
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

    private final RunAccess runs;

    public RunAccessController(RunAccess runs) {
        this.runs = runs;
    }

    /** The token is in the body, because URLs end up in logs. */
    @PostMapping("/run-grants")
    public ResponseEntity<RunGrant> find(@RequestBody GrantRequest request) {
        return runs.find(request.token())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/runs/{id}/attempts/{attempt}/workspace")
    public ResponseEntity<Void> openWorkspace(@PathVariable UUID id, @PathVariable int attempt) {
        var opened = runs.openWorkspace(new RunId(id), attempt);
        return ResponseEntity.status(opened ? HttpStatus.NO_CONTENT : HttpStatus.CONFLICT).build();
    }

    public record GrantRequest(String token) {}
}
