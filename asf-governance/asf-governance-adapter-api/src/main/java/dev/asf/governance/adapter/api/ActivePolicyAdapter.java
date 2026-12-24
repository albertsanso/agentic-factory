package dev.asf.governance.adapter.api;

import dev.asf.governance.api.ActivePolicy;
import dev.asf.governance.api.PolicyDemands;
import dev.asf.governance.core.ActivePolicyDetails;
import dev.asf.governance.core.application.findactivepolicy.FindActivePolicyQuery;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link ActivePolicy} to other contexts in the same process. */
public class ActivePolicyAdapter implements ActivePolicy {

    private final QueryBus queries;

    public ActivePolicyAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public PolicyDemands demands() {
        DomainQueryResponse<ActivePolicyDetails> response = queries.push(new FindActivePolicyQuery());
        var policy = response.getResponse().policy();
        return new PolicyDemands(
                policy.version().toString(),
                policy.approvals(),
                policy.classes().stream()
                        .map(riskClass -> new PolicyDemands.RiskClass(
                                riskClass.name(),
                                riskClass.approvals(),
                                riskClass.specification(),
                                riskClass.checks()))
                        .toList(),
                response.getResponse().versionsWithClasses().stream()
                        .map(Object::toString)
                        .toList());
    }
}
