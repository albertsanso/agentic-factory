package dev.asf.governance.core.application.publishpolicies;

import dev.asf.governance.core.MandatoryRules;
import dev.asf.governance.core.PolicyExamples;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.model.PublishedPolicy;
import dev.asf.governance.core.domain.port.PolicyEngine;
import dev.asf.governance.core.domain.port.PolicyRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Only new versions are checked. One that is published stays valid when a later release demands more: its activation
 * checks the mandatory rules again.
 */
public class PublishPoliciesCommandHandler extends DomainCommandHandler<PublishPoliciesCommand> {

    private final PolicyRepository repository;
    private final PolicyEngine engine;
    private final Clock clock;

    public PublishPoliciesCommandHandler(PolicyRepository repository, PolicyEngine engine, Clock clock) {
        this.repository = repository;
        this.engine = engine;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(PublishPoliciesCommand command) {
        var unpublished = new ArrayList<Policy>();
        for (var policy : command.policies()) {
            var published = repository.find(policy.version());
            if (published.isEmpty()) {
                var problem = MandatoryRules.problem(policy).or(() -> PolicyExamples.problem(engine, policy));
                if (problem.isPresent()) {
                    return refuse(command, problem.get());
                }
                unpublished.add(policy);
            } else if (!published.get().policy().equals(policy)) {
                return refuse(command, "Policy %s is published with other content. A change needs a new version."
                        .formatted(policy.version()));
            }
        }
        if (!unpublished.isEmpty()) {
            repository.add(unpublished, clock.instant());
        }
        if (repository.latestActivation().isEmpty()) {
            var highest = repository.all().stream()
                    .map(PublishedPolicy::version)
                    .max(Comparator.naturalOrder());
            if (highest.isEmpty()) {
                return refuse(command, "There is no policy version. Each one has a folder of its own, such as 1.0.0");
            }
            // Another process that started at the same time may have been first: its activation holds.
            repository.add(PolicyActivation.initial(highest.get(), clock.instant()));
        }
        return DomainCommandResponse.successResponse(unpublished.size());
    }

    private static DomainCommandResponse refuse(PublishPoliciesCommand command, String problem) {
        return DomainCommandResponse.failResponse("%s: %s".formatted(command.source(), problem));
    }
}
