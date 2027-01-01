package dev.asf.governance.adapter.api;

import dev.asf.governance.api.AutomaticMerges;
import dev.asf.governance.api.MergeDecision;
import dev.asf.governance.api.MergeReason;
import dev.asf.governance.core.SwitchDetails;
import dev.asf.governance.core.application.decideautomaticmerge.DecideAutomaticMergeQuery;
import dev.asf.governance.core.application.findautomaticmerging.FindAutomaticMergingQuery;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link AutomaticMerges} to other contexts in the same process. */
public class AutomaticMergesAdapter implements AutomaticMerges {

    private final QueryBus queries;

    public AutomaticMergesAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public MergeDecision decide(WorkItemId workItemId, RunId runId, String changeDigest) {
        DomainQueryResponse<dev.asf.governance.core.MergeDecision> response =
                queries.push(new DecideAutomaticMergeQuery(workItemId, runId, changeDigest));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        var decided = response.getResponse();
        return new MergeDecision(
                decided.reasons().stream()
                        .map(reason -> new MergeReason(reason.code(), reason.detail()))
                        .toList(),
                decided.tier(),
                decided.policyVersion());
    }

    @Override
    public Optional<Stop> stop() {
        DomainQueryResponse<SwitchDetails> response = queries.push(new FindAutomaticMergingQuery(null));
        return response.isSuccess() && response.getResponse().stopped()
                ? Optional.of(new Stop(response.getResponse().actor(), response.getResponse().at()))
                : Optional.empty();
    }
}
