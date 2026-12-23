package dev.asf.governance.core.application.findpolicies;

import dev.asf.governance.core.PolicyVersions;
import dev.asf.governance.core.PolicyVersions.Published;
import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.port.PolicyRepository;
import java.util.Comparator;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPoliciesQueryHandler extends DomainQueryHandler<FindPoliciesQuery, PolicyVersions> {

    private final PolicyRepository policies;

    public FindPoliciesQueryHandler(PolicyRepository policies) {
        this.policies = policies;
    }

    @Override
    public DomainQueryResponse<PolicyVersions> handle(FindPoliciesQuery query) {
        return DomainQueryResponse.sucessResponse(new PolicyVersions(
                policies.latestActivation().map(PolicyActivation::version).orElse(null),
                policies.all().stream()
                        .map(published -> new Published(published.version(), published.publishedAt()))
                        .sorted(Comparator.comparing(Published::version).reversed())
                        .toList()));
    }
}
