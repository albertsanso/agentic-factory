package dev.asf.workmanagement.core.application.findworkoutcomes;

import dev.asf.governance.api.WorkHistory;
import dev.asf.governance.api.WorkHistory.EndedWork;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.DeliveryFigures;
import dev.asf.workmanagement.core.DeliveryFigures.Judgement;
import dev.asf.workmanagement.core.EndedChange;
import dev.asf.workmanagement.core.EndedChanges;
import dev.asf.workmanagement.core.WorkResult;
import dev.asf.workmanagement.core.WorkResult.State;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** What people accepted is decided by {@link DeliveryFigures}, as for the figures of delivery. */
public class FindWorkOutcomesQueryHandler extends DomainQueryHandler<FindWorkOutcomesQuery, List<WorkResult>> {

    private final EndedChanges changes;
    private final WorkHistory history;

    public FindWorkOutcomesQueryHandler(EndedChanges changes, WorkHistory history) {
        this.changes = changes;
        this.history = history;
    }

    @Override
    public DomainQueryResponse<List<WorkResult>> handle(FindWorkOutcomesQuery query) {
        if (query.workItemIds().isEmpty()) {
            return DomainQueryResponse.sucessResponse(List.of());
        }
        var ended = history.ended(query.workItemIds());
        var byId = ended.stream().collect(Collectors.toMap(EndedWork::workItemId, Function.identity()));
        var changed = changes.of(ended).stream()
                .collect(Collectors.toMap(change -> change.work().id(), Function.identity()));
        var rounds = history.reworkRounds(query.workItemIds());
        return DomainQueryResponse.sucessResponse(query.workItemIds().stream()
                .map(id -> result(id, byId.get(id), changed.get(id), rounds.getOrDefault(id, 0)))
                .toList());
    }

    /** {@code change} is null for work that has not ended, and for a review, which changes nothing. */
    private static WorkResult result(WorkItemId id, EndedWork end, EndedChange change, int rounds) {
        if (end == null) {
            return new WorkResult(id, State.OPEN, null, Judgement.NOT_DECIDED, rounds);
        }
        var state = end.done()
                ? State.DONE
                : change != null && change.closed() ? State.CLOSED : State.CANCELLED;
        return new WorkResult(
                id, state, end.at(), change == null ? Judgement.NOT_DECIDED : DeliveryFigures.judgement(change), rounds);
    }
}
