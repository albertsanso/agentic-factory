package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.ContextPackLedger;
import dev.asf.agentexecution.api.ContextPackReport;
import dev.asf.agentexecution.core.RecordedContextPack;
import dev.asf.agentexecution.core.application.findcontextpacks.FindContextPacksQuery;
import dev.asf.agentexecution.core.application.recordcontextpack.RecordContextPackCommand;
import dev.asf.agentexecution.core.domain.model.ContextInclusion;
import dev.asf.agentexecution.core.domain.model.ContextPack;
import dev.asf.agentexecution.core.domain.model.ContextPart;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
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

/**
 * Serves {@link ContextPackLedger} to the tool gateway, and the records of a work item to operators and auditors.
 * The IDs in the path count, not those in the body.
 */
@RestController
public class ContextPackController {

    private final CommandBus commands;
    private final QueryBus queries;

    public ContextPackController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping("/runs/{id}/attempts/{attempt}/context-pack")
    public ResponseEntity<Void> record(
            @PathVariable UUID id, @PathVariable int attempt, @RequestBody ContextPackReport report) {
        ContextPack pack;
        try {
            pack = new ContextPack(
                    new RunId(id),
                    attempt,
                    report.commit(),
                    report.estimatedTokens(),
                    report.parts().stream()
                            .map(part -> new ContextPart(
                                    part.path(),
                                    part.rank(),
                                    part.size(),
                                    part.sha256(),
                                    ContextInclusion.valueOf(part.inclusion().name())))
                            .toList(),
                    report.reason());
        } catch (IllegalArgumentException | NullPointerException e) {
            return ResponseEntity.badRequest().build();
        }
        var recorded = commands.push(new RecordContextPackCommand(pack)).isSuccess();
        return ResponseEntity.status(recorded ? HttpStatus.NO_CONTENT : HttpStatus.CONFLICT).build();
    }

    @GetMapping("/work-items/{id}/context-packs")
    public ContextPacks contextPacks(@PathVariable UUID id) {
        DomainQueryResponse<List<RecordedContextPack>> response =
                queries.push(new FindContextPacksQuery(new WorkItemId(id)));
        return new ContextPacks(response.getResponse().stream().map(ContextPackController::attempt).toList());
    }

    private static Attempt attempt(RecordedContextPack recorded) {
        var pack = recorded.pack();
        return new Attempt(
                pack.runId().value(),
                recorded.stage(),
                recorded.agentRole(),
                recorded.agentVersion().toString(),
                pack.attempt(),
                recorded.recorded(),
                pack.commit(),
                pack.estimatedTokens(),
                pack.reason(),
                pack.parts().stream()
                        .map(part -> new Part(
                                part.path(), part.rank(), part.size(), part.sha256(), part.inclusion().name()))
                        .toList());
    }

    public record ContextPacks(List<Attempt> attempts) {}

    public record Attempt(
            UUID runId,
            String stage,
            String agentRole,
            String agentVersion,
            int attempt,
            Instant recordedAt,
            String commit,
            int estimatedTokens,
            String reason,
            List<Part> parts) {}

    public record Part(String path, int rank, long size, String sha256, String inclusion) {}
}
