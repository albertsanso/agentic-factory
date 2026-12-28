package dev.asf.agentexecution.persistence.modelcall;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.agentexecution.api.ModelUsageRecorded;
import dev.asf.agentexecution.core.domain.event.ModelUsageRecordedEvent;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.Cost;
import dev.asf.agentexecution.core.domain.model.ModelCall;
import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.UsageLine;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.albertsanso.commons.event.Event;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ModelCallRepositoryJpa implements ModelCallRepository {

    private final ModelCallRepositoryHelper helper;
    private final Outbox outbox;

    ModelCallRepositoryJpa(ModelCallRepositoryHelper helper, Outbox outbox) {
        this.helper = helper;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void insertIfAbsent(ModelCall call) {
        var said = call.content();
        if (helper.insertIfAbsent(
                        call.id(),
                        call.runId().value(),
                        call.answeredAt(),
                        said == null ? null : said.attempt(),
                        said != null && said.shortened())
                == 0) {
            return;
        }
        for (int position = 0; position < call.usages().size(); position++) {
            var usage = call.usages().get(position);
            helper.insertUsage(
                    call.id(),
                    position,
                    usage.model(),
                    usage.inputTokens(),
                    usage.cacheWrite5mTokens(),
                    usage.cacheWrite1hTokens(),
                    usage.cacheReadTokens(),
                    usage.outputTokens(),
                    usage.costUsd());
        }
        for (var redaction : call.redactions()) {
            helper.insertRedaction(call.runId().value(), redaction.place(), redaction.kind());
        }
        var content = call.content();
        if (content != null) {
            helper.insertContent(
                    call.id(),
                    call.runId().value(),
                    content.workItemId().value(),
                    content.attempt(),
                    content.firstTurn(),
                    call.answeredAt(),
                    content.sha256(),
                    content.bytes(),
                    content.omitted());
        }
        call.getEvents().stream().map(ModelCallRepositoryJpa::published).forEach(outbox::append);
    }

    @Override
    public Cost costOfRun(RunId runId) {
        return cost(helper.costOfRun(runId.value()));
    }

    @Override
    public Cost costOfWorkItem(WorkItemId workItemId) {
        return cost(helper.costOfWorkItem(workItemId.value()));
    }

    @Override
    public Map<WorkItemId, Cost> costOfWorkItems(Collection<WorkItemId> workItemIds) {
        return helper.costOfWorkItems(workItemIds.stream().map(WorkItemId::value).toList()).stream()
                .collect(Collectors.toMap(
                        row -> new WorkItemId(row.workItemId()),
                        row -> cost(new CostRow(row.costUsd(), row.unpriced()))));
    }

    @Override
    public Map<WorkItemId, Map<String, Cost>> costByRole(Collection<WorkItemId> workItemIds) {
        return helper.costByRole(workItemIds.stream().map(WorkItemId::value).toList()).stream()
                .collect(Collectors.groupingBy(
                        row -> new WorkItemId(row.workItemId()),
                        Collectors.toMap(
                                RoleCostRow::agentRole, row -> cost(new CostRow(row.costUsd(), row.unpriced())))));
    }

    private static Cost cost(CostRow row) {
        return new Cost(row.costUsd() == null ? BigDecimal.ZERO : row.costUsd(), row.unpriced() == 0);
    }

    @Override
    public List<UsageLine> usage(WorkItemId workItemId) {
        return helper.findUsage(workItemId.value()).stream()
                .map(ModelCallRepositoryJpa::line)
                .toList();
    }

    private static UsageLine line(UsageRow row) {
        var usage = row.model() == null
                ? null
                : new ModelUsage(
                        row.model(),
                        row.inputTokens(),
                        row.cacheWrite5mTokens(),
                        row.cacheWrite1hTokens(),
                        row.cacheReadTokens(),
                        row.outputTokens(),
                        row.costUsd());
        return new UsageLine(
                new RunId(row.runId()),
                row.stage(),
                row.agentRole(),
                AgentVersionNumber.parse(row.agentVersion()),
                row.status(),
                row.attempt(),
                row.callId(),
                usage,
                row.task());
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case ModelUsageRecordedEvent e -> new ModelUsageRecorded(
                    e.callId(),
                    e.runId(),
                    e.workItemId(),
                    e.stage(),
                    e.agentRole(),
                    e.answeredAt(),
                    e.usages().stream()
                            .map(usage -> new ModelCallUsage.Attempt(
                                    usage.model(),
                                    usage.inputTokens(),
                                    usage.cacheWrite5mTokens(),
                                    usage.cacheWrite1hTokens(),
                                    usage.cacheReadTokens(),
                                    usage.outputTokens(),
                                    usage.costUsd()))
                            .toList(),
                    e.redactions().stream()
                            .map(redaction -> new ModelCallUsage.Redaction(redaction.place(), redaction.kind()))
                            .toList(),
                    e.contentSha256());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
