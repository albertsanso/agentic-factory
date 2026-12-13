package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.platform.kernel.RunId;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Serves {@link RunQueue} to the agent workers. */
@RestController
@RequestMapping("/runs")
public class RunController {

    private final RunQueue runs;

    public RunController(RunQueue runs) {
        this.runs = runs;
    }

    @PostMapping("/claim")
    public ResponseEntity<ClaimedRun> claim() {
        return runs.claim().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/{id}/attempts/{attempt}/lease")
    public ResponseEntity<Void> renew(@PathVariable UUID id, @PathVariable int attempt) {
        var renewed = runs.renew(new RunId(id), attempt);
        return ResponseEntity.status(renewed ? HttpStatus.NO_CONTENT : HttpStatus.CONFLICT).build();
    }

    @PostMapping("/{id}/attempts/{attempt}/succeeded")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void succeeded(@PathVariable UUID id, @PathVariable int attempt, @RequestBody RunResult.Succeeded result) {
        runs.finish(new RunId(id), attempt, result);
    }

    @PostMapping("/{id}/attempts/{attempt}/failed")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void failed(@PathVariable UUID id, @PathVariable int attempt, @RequestBody RunResult.Failed result) {
        runs.finish(new RunId(id), attempt, result);
    }
}
