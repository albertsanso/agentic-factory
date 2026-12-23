package dev.asf.governance.core.application.publishpolicies;

import dev.asf.governance.core.domain.model.Policy;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Stores the versions that are new, and activates the highest one if none ever was. Fails with a reason, having stored
 * nothing, if a new version breaks a mandatory rule or one of its examples, if a stored version has other content, or
 * if there is no version at all.
 */
public class PublishPoliciesCommand extends DomainCommand {

    private final List<Policy> policies;
    private final String source;

    /** {@code source} says in messages where the policies come from. */
    public PublishPoliciesCommand(List<Policy> policies, String source) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.policies = List.copyOf(policies);
        this.source = source;
    }

    public List<Policy> policies() {
        return policies;
    }

    public String source() {
        return source;
    }
}
