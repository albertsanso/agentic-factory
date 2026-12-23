package dev.asf.governance.core.application.findpolicyactivations;

import dev.asf.governance.core.PolicyActivationDetails;
import dev.asf.governance.core.domain.port.PolicyRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPolicyActivationsQueryHandler
        extends DomainQueryHandler<FindPolicyActivationsQuery, List<PolicyActivationDetails>> {

    private final PolicyRepository policies;

    public FindPolicyActivationsQueryHandler(PolicyRepository policies) {
        this.policies = policies;
    }

    @Override
    public DomainQueryResponse<List<PolicyActivationDetails>> handle(FindPolicyActivationsQuery query) {
        return DomainQueryResponse.sucessResponse(policies.activations().reversed().stream()
                .map(activation -> new PolicyActivationDetails(
                        activation.version().toString(),
                        activation.previous() == null ? null : activation.previous().toString(),
                        activation.actor(),
                        activation.activatedAt(),
                        activation.reason()))
                .toList());
    }
}
