package dev.asf.execution.rest;

import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.application.createsandbox.CreateSandboxCommand;
import dev.asf.execution.core.application.destroysandbox.DestroySandboxCommand;
import dev.asf.execution.core.application.drainegress.DrainEgressCommand;
import dev.asf.execution.core.application.findsandboxchanges.FindSandboxChangesQuery;
import dev.asf.execution.core.application.runprogram.RunProgramCommand;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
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

    private final CommandBus commands;
    private final QueryBus queries;

    public SandboxController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void create(@RequestBody SandboxSpec spec) {
        var start = spec.start();
        push(new CreateSandboxCommand(
                new SandboxKey(spec.id().runId(), spec.id().attempt()),
                spec.repository(),
                start == null ? null : new Changes(start.baseCommit(), start.patch(), start.threeWay())));
    }

    @PostMapping("/{runId}/{attempt}/commands")
    public CommandResult run(@PathVariable UUID runId, @PathVariable int attempt, @RequestBody Command command) {
        var program = new Program(
                command.arguments(), command.stdin(), command.timeout(), command.maxOutputBytes());
        var result = (ProgramResult) push(new RunProgramCommand(key(runId, attempt), program));
        return new CommandResult(
                result.exitCode(),
                result.stdout(),
                result.stderr(),
                result.truncated(),
                result.timedOut(),
                requests(result.egress()));
    }

    /** Takes the records, so it is a POST. */
    @PostMapping("/{runId}/{attempt}/egress")
    @SuppressWarnings("unchecked")
    public List<EgressRequest> egress(@PathVariable UUID runId, @PathVariable int attempt) {
        return requests((List<EgressRecord>) push(new DrainEgressCommand(key(runId, attempt))));
    }

    private static List<EgressRequest> requests(List<EgressRecord> records) {
        return records.stream()
                .map(r -> new EgressRequest(r.sequence(), r.time(), r.host(), r.port(), r.decision(), r.reason()))
                .toList();
    }

    @GetMapping("/{runId}/{attempt}/changes")
    public ResponseEntity<ChangeSet> changes(@PathVariable UUID runId, @PathVariable int attempt) {
        DomainQueryResponse<Changes> response = queries.push(new FindSandboxChangesQuery(key(runId, attempt)));
        if (!response.isSuccess()) {
            return ResponseEntity.noContent().build();
        }
        var changes = response.getResponse();
        return ResponseEntity.ok(new ChangeSet(changes.baseCommit(), changes.patch()));
    }

    @DeleteMapping("/{runId}/{attempt}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void destroy(@PathVariable UUID runId, @PathVariable int attempt) {
        push(new DestroySandboxCommand(key(runId, attempt)));
    }

    @ExceptionHandler
    ProblemDetail onFailure(SandboxFailure e) {
        var status =
                switch (e.reason()) {
                    case REJECTED -> HttpStatus.UNPROCESSABLE_CONTENT;
                    case LOST -> HttpStatus.GONE;
                    case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
                };
        return ProblemDetail.forStatusAndDetail(status, e.getMessage());
    }

    private Object push(DomainCommand command) {
        var response = commands.push(command);
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return response.getResponse();
    }

    private static SandboxKey key(UUID runId, int attempt) {
        return new SandboxKey(new RunId(runId), attempt);
    }
}
