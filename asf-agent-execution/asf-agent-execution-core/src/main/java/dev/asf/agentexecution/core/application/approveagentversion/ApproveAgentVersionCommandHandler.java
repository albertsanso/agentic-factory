package dev.asf.agentexecution.core.application.approveagentversion;

import dev.asf.agentexecution.core.VersionRejection;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import java.time.Clock;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ApproveAgentVersionCommandHandler extends DomainCommandHandler<ApproveAgentVersionCommand> {

    private final PublishedVersions versions;
    private final Clock clock;

    public ApproveAgentVersionCommandHandler(PublishedVersions versions, Clock clock) {
        this.versions = versions;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ApproveAgentVersionCommand command) {
        var found = find(command);
        if (found.isEmpty()) {
            return refuse(new VersionRejection.NotFound());
        }
        var version = found.get();
        var refusal = version.whyNotApproved(command.actor());
        if (refusal.isPresent()) {
            return refuse(new VersionRejection.Refused(refusal.get()));
        }
        version.approve(command.actor(), clock.instant());
        return versions.decide(version)
                ? DomainCommandResponse.successResponse(version.version().number())
                // Somebody else decided meanwhile.
                : refuse(new VersionRejection.Refused(
                        find(command).orElseThrow().whyNotDeclined().orElseThrow()));
    }

    private Optional<PublishedVersion> find(ApproveAgentVersionCommand command) {
        try {
            return versions.find(command.role(), AgentVersionNumber.parse(command.version()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static DomainCommandResponse refuse(VersionRejection rejection) {
        return DomainCommandResponse.failResponse(rejection);
    }
}
