package dev.asf.agentexecution.core.application.findusage;

import dev.asf.agentexecution.core.UsageReport;
import dev.asf.agentexecution.core.domain.model.UsageLine;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindUsageQueryHandler extends DomainQueryHandler<FindUsageQuery, UsageReport> {

    private final ModelCallRepository calls;

    private final AgentPinRepository pins;

    public FindUsageQueryHandler(ModelCallRepository calls, AgentPinRepository pins) {
        this.pins = pins;
        this.calls = calls;
    }

    @Override
    public DomainQueryResponse<UsageReport> handle(FindUsageQuery query) {
        var lines = calls.usage(query.workItemId());
        var byRun = lines.stream()
                .collect(Collectors.groupingBy(UsageLine::runId, LinkedHashMap::new, Collectors.toList()));
        var runs = new ArrayList<UsageReport.RunUsage>();
        byRun.forEach((runId, ofRun) -> {
            var run = ofRun.getFirst();
            runs.add(new UsageReport.RunUsage(
                    runId,
                    run.stage(),
                    run.agentRole(),
                    run.agentVersion(),
                    run.status(),
                    run.attempts(),
                    figures(ofRun),
                    run.task()));
        });
        return DomainQueryResponse.sucessResponse(new UsageReport(figures(lines), pins.of(query.workItemId()), List.copyOf(runs)));
    }

    private static UsageReport.Figures figures(List<UsageLine> lines) {
        var callIds = lines.stream().map(UsageLine::callId).filter(Objects::nonNull).distinct().count();
        var usages = lines.stream().map(UsageLine::usage).filter(Objects::nonNull).toList();
        long input = 0;
        long cacheWrite = 0;
        long cacheRead = 0;
        long output = 0;
        var cost = BigDecimal.ZERO;
        var complete = true;
        var models = new LinkedHashSet<String>();
        for (var usage : usages) {
            input += usage.inputTokens();
            cacheWrite += usage.cacheWrite5mTokens() + usage.cacheWrite1hTokens();
            cacheRead += usage.cacheReadTokens();
            output += usage.outputTokens();
            if (usage.costUsd() == null) {
                complete = false;
            } else {
                cost = cost.add(usage.costUsd());
            }
            models.add(usage.model());
        }
        return new UsageReport.Figures(
                Math.toIntExact(callIds), input, cacheWrite, cacheRead, output, cost, complete, List.copyOf(models));
    }
}
