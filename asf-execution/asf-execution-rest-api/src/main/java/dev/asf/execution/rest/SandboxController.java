package dev.asf.execution.rest;

import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.RunId;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/sandboxes")
public class SandboxController {

    private final SandboxApi sandboxes;

    public SandboxController(SandboxApi sandboxes) {
        this.sandboxes = sandboxes;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void create(@RequestBody SandboxSpec spec) {
        sandboxes.create(spec);
    }

    @PostMapping("/{runId}/{attempt}/commands")
    public CommandResult run(@PathVariable UUID runId, @PathVariable int attempt, @RequestBody Command command) {
        return sandboxes.run(id(runId, attempt), command);
    }

    @GetMapping("/{runId}/{attempt}/changes")
    public ResponseEntity<ChangeSet> changes(@PathVariable UUID runId, @PathVariable int attempt) {
        return sandboxes
                .changes(id(runId, attempt))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/{runId}/{attempt}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void destroy(@PathVariable UUID runId, @PathVariable int attempt) {
        sandboxes.destroy(id(runId, attempt));
    }

    @ExceptionHandler
    ProblemDetail onFailure(SandboxException e) {
        var status =
                switch (e.reason()) {
                    case REJECTED -> HttpStatus.UNPROCESSABLE_CONTENT;
                    case LOST -> HttpStatus.GONE;
                    case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
                };
        return ProblemDetail.forStatusAndDetail(status, e.getMessage());
    }

    private static SandboxId id(UUID runId, int attempt) {
        return new SandboxId(new RunId(runId), attempt);
    }
}
