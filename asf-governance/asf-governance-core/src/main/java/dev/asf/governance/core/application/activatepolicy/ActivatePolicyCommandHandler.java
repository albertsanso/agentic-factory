package dev.asf.governance.core.application.activatepolicy;

import dev.asf.governance.core.MandatoryRules;
import dev.asf.governance.core.PolicyRefusal;
import dev.asf.governance.core.PolicyRejection;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.PolicyRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ActivatePolicyCommandHandler extends DomainCommandHandler<ActivatePolicyCommand> {

    /** Fixed: a setting for it would be a way around it. */
    private static final String SECURITY = "security";

    private final PolicyRepository policies;
    private final Approvers approvers;
    private final Clock clock;

    public ActivatePolicyCommandHandler(PolicyRepository policies, Approvers approvers, Clock clock) {
        this.policies = policies;
        this.approvers = approvers;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ActivatePolicyCommand command) {
        if (!approvers.rolesOf(command.actor()).contains(SECURITY)) {
            return refuse(
                    PolicyRejection.NOT_A_SECURITY_APPROVER,
                    "Only a person with the approver role 'security' can activate a policy version");
        }
        if (command.reason() == null) {
            return refuse(PolicyRejection.NO_REASON, "An activation needs a reason");
        }
        PolicyVersion version;
        try {
            version = PolicyVersion.parse(command.version());
        } catch (IllegalArgumentException e) {
            return refuse(PolicyRejection.UNKNOWN_VERSION, e.getMessage());
        }
        var published = policies.find(version);
        if (published.isEmpty()) {
            return refuse(PolicyRejection.UNKNOWN_VERSION, "There is no published policy version " + version);
        }
        var latest = policies.latestActivation()
                .orElseThrow(() -> new IllegalStateException("No policy version is active"));
        if (!latest.version().toString().equals(command.against())) {
            return refuse(
                    PolicyRejection.NOT_THE_ACTIVE_VERSION,
                    "The active policy version is %s and not %s: compare with it and ask again"
                            .formatted(latest.version(), command.against()));
        }
        if (latest.version().equals(version)) {
            return refuse(PolicyRejection.ALREADY_ACTIVE, "Policy version %s is active already".formatted(version));
        }
        var broken = MandatoryRules.problem(published.get().policy());
        if (broken.isPresent()) {
            return refuse(PolicyRejection.MANDATORY_RULE_BROKEN, broken.get());
        }
        if (!policies.add(latest.followedBy(version, command.actor(), command.reason(), clock.instant()))) {
            var active = policies.latestActivation().orElseThrow().version();
            return refuse(
                    PolicyRejection.NOT_THE_ACTIVE_VERSION,
                    "Another activation came first, and policy version %s is active: compare with it and ask again"
                            .formatted(active));
        }
        return DomainCommandResponse.successResponse(version.toString());
    }

    private static DomainCommandResponse refuse(PolicyRejection rejection, String message) {
        return DomainCommandResponse.failResponse(new PolicyRefusal(rejection, message));
    }
}
