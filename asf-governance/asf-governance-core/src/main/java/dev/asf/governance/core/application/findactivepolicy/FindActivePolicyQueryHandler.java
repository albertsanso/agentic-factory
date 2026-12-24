package dev.asf.governance.core.application.findactivepolicy;

import dev.asf.governance.core.ActivePolicyDetails;
import dev.asf.governance.core.domain.model.PublishedPolicy;
import dev.asf.governance.core.domain.port.PolicyRepository;
import java.util.Comparator;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindActivePolicyQueryHandler extends DomainQueryHandler<FindActivePolicyQuery, ActivePolicyDetails> {

    private final PolicyRepository policies;

    public FindActivePolicyQueryHandler(PolicyRepository policies) {
        this.policies = policies;
    }

    @Override
    public DomainQueryResponse<ActivePolicyDetails> handle(FindActivePolicyQuery query) {
        var active = policies.active()
                .orElseThrow(() -> new IllegalStateException("No policy version is active"));
        return DomainQueryResponse.sucessResponse(new ActivePolicyDetails(
                active.policy(),
                policies.all().stream()
                        .filter(published -> !published.policy().classes().isEmpty())
                        .map(PublishedPolicy::version)
                        .sorted(Comparator.reverseOrder())
                        .toList()));
    }
}
