package dev.asf.governance.core.application.findpolicy;

import dev.asf.governance.core.MandatoryRules;
import dev.asf.governance.core.PolicyDetails;
import dev.asf.governance.core.PublishedPolicies;
import dev.asf.governance.core.domain.port.PolicyRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPolicyQueryHandler extends DomainQueryHandler<FindPolicyQuery, PolicyDetails> {

    private final PolicyRepository policies;

    public FindPolicyQueryHandler(PolicyRepository policies) {
        this.policies = policies;
    }

    @Override
    public DomainQueryResponse<PolicyDetails> handle(FindPolicyQuery query) {
        return PublishedPolicies.find(policies, query.version())
                .map(published -> DomainQueryResponse.sucessResponse(new PolicyDetails(
                        published.policy(),
                        published.publishedAt(),
                        policies.latestActivation()
                                .filter(latest -> latest.version().equals(published.version()))
                                .isPresent(),
                        MandatoryRules.patterns())))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
