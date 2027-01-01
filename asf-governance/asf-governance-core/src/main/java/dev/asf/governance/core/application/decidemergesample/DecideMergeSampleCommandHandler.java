package dev.asf.governance.core.application.decidemergesample;

import dev.asf.governance.core.MergeRefusal;
import dev.asf.governance.core.MergeRefusedException;
import dev.asf.governance.core.MergeRejection;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** It does not check access to the project: over HTTP the separation of projects does. */
public class DecideMergeSampleCommandHandler extends DomainCommandHandler<DecideMergeSampleCommand> {

    private final MergeSampleRepository samples;
    private final Approvers approvers;
    private final Clock clock;

    public DecideMergeSampleCommandHandler(MergeSampleRepository samples, Approvers approvers, Clock clock) {
        this.samples = samples;
        this.approvers = approvers;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(DecideMergeSampleCommand command) {
        var roles = approvers.rolesOf(command.actor(), command.workItemId());
        try {
            var found = samples.update(command.workItemId(), sample -> sample.review(
                    command.actor(), roles, command.mergeCommit(), command.defect(), command.description(),
                    clock.instant()));
            return found
                    ? DomainCommandResponse.successResponse(command.workItemId())
                    : DomainCommandResponse.failResponse(MergeRefusal.of(MergeRejection.UNKNOWN));
        } catch (MergeRefusedException e) {
            return DomainCommandResponse.failResponse(MergeRefusal.of(e.rejection()));
        }
    }
}
