package dev.asf.issuetracking.core.application.forgetfirstlooks;

import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository.Look;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Run at a start, with what is configured: issues that are switched on again do not start what piled up. */
public class ForgetFirstLooksCommand extends DomainCommand {

    private final Set<Look> configured;

    public ForgetFirstLooksCommand(Set<Look> configured) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.configured = Set.copyOf(configured);
    }

    public Set<Look> configured() {
        return configured;
    }
}
