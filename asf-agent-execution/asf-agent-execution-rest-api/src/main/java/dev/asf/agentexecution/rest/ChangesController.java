package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.RunApi;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The result of the agents' work until change delivery can open pull requests: apply it with "git apply". */
@RestController
public class ChangesController {

    private final RunApi runs;

    public ChangesController(RunApi runs) {
        this.runs = runs;
    }

    @GetMapping(path = "/work-items/{id}/changes", produces = "text/x-diff;charset=UTF-8")
    public ResponseEntity<String> changes(@PathVariable UUID id) {
        return runs.changes(new WorkItemId(id))
                .map(c -> ResponseEntity.ok()
                        .header("X-Base-Commit", c.baseCommit())
                        .body(c.patch()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
