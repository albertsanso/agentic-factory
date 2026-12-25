package dev.asf.agentexecution.core.application.publishagentversion;

import dev.asf.agentexecution.core.AgentDefinitionCheck.Problem;
import dev.asf.agentexecution.core.VersionDrafts;
import dev.asf.agentexecution.core.VersionRejection;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class PublishAgentVersionCommandHandler extends DomainCommandHandler<PublishAgentVersionCommand> {

    /** Each try is lost only to another publication that succeeded. */
    private static final int TRIES = 10;

    private final VersionDrafts drafts;
    private final PublishedVersions versions;
    private final Clock clock;

    public PublishAgentVersionCommandHandler(VersionDrafts drafts, PublishedVersions versions, Clock clock) {
        this.drafts = drafts;
        this.versions = versions;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(PublishAgentVersionCommand command) {
        for (int i = 0; i < TRIES; i++) {
            // Made again each time: the one that came first may be equal to this one, or have taken its number.
            var found = drafts.draft(command.role(), command.base(), command.changes());
            if (found.isEmpty()) {
                return refuse(new VersionRejection.NotFound());
            }
            var draft = found.get();
            var problems = new ArrayList<>(draft.problems());
            if (command.reason() == null) {
                problems.add(new Problem("reason", "reason is required"));
            }
            if (!problems.isEmpty()) {
                return refuse(new VersionRejection.Invalid(List.copyOf(problems)));
            }
            if (draft.same() != null) {
                return refuse(new VersionRejection.Refused("%s@%s is the same: nothing differs from it"
                        .formatted(command.role(), draft.same())));
            }
            var version = PublishedVersion.publish(
                    draft.version(), draft.base(), draft.changed(), !draft.additionalTools().isEmpty(),
                    command.actor(), command.reason(), clock.instant());
            if (versions.add(version)) {
                return DomainCommandResponse.successResponse(draft.number());
            }
        }
        return refuse(new VersionRejection.Refused(
                "Other versions of the role %s were published at the same time: try again".formatted(command.role())));
    }

    private static DomainCommandResponse refuse(VersionRejection rejection) {
        return DomainCommandResponse.failResponse(rejection);
    }
}
