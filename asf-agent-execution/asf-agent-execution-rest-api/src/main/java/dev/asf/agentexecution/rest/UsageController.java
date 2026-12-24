package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.core.UsageReport;
import dev.asf.agentexecution.core.application.findusage.FindUsageQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** What the model calls of a work item used and cost, and the agent versions that did its work. */
@RestController
public class UsageController {

    private final QueryBus queries;

    public UsageController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/work-items/{id}/usage")
    public UsageResponse usage(@PathVariable UUID id) {
        DomainQueryResponse<UsageReport> response = queries.push(new FindUsageQuery(new WorkItemId(id)));
        var report = response.getResponse();
        var total = report.total();
        return new UsageResponse(
                new Total(
                        total.calls(),
                        total.inputTokens(),
                        total.cacheWriteTokens(),
                        total.cacheReadTokens(),
                        total.outputTokens(),
                        total.costUsd(),
                        total.costComplete(),
                        total.models()),
                report.agents().stream()
                        .map(pin -> new Agent(pin.role(), pin.version().toString()))
                        .toList(),
                report.runs().stream().map(UsageController::run).toList());
    }

    private static Run run(UsageReport.RunUsage run) {
        var figures = run.figures();
        return new Run(
                run.runId().value(),
                run.stage(),
                run.agentRole(),
                run.agentVersion().toString(),
                run.status().name(),
                run.attempts(),
                figures.calls(),
                figures.inputTokens(),
                figures.cacheWriteTokens(),
                figures.cacheReadTokens(),
                figures.outputTokens(),
                figures.costUsd(),
                figures.costComplete(),
                figures.models(),
                run.task());
    }

    public record UsageResponse(Total total, List<Agent> agents, List<Run> runs) {}

    /** The version of a role that the work item uses. */
    public record Agent(String role, String version) {}

    public record Total(
            int calls,
            long inputTokens,
            long cacheWriteTokens,
            long cacheReadTokens,
            long outputTokens,
            BigDecimal costUsd,
            boolean costComplete,
            List<String> models) {}

    /** {@code task} is the task of a plan that the run worked on, or null. */
    public record Run(
            UUID runId,
            String stage,
            String agentRole,
            String agentVersion,
            String status,
            int attempts,
            int calls,
            long inputTokens,
            long cacheWriteTokens,
            long cacheReadTokens,
            long outputTokens,
            BigDecimal costUsd,
            boolean costComplete,
            List<String> models,
            String task) {}
}
