package dev.asf.governance.core.application.resumeautomaticmerging;

import dev.asf.governance.core.MergeRefusal;
import dev.asf.governance.core.MergeRejection;
import dev.asf.governance.core.domain.model.AutomaticMergeSwitch;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.AutomaticMergeSwitchRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ResumeAutomaticMergingCommandHandler extends DomainCommandHandler<ResumeAutomaticMergingCommand> {

    private final AutomaticMergeSwitchRepository switches;
    private final Approvers approvers;
    private final Clock clock;

    public ResumeAutomaticMergingCommandHandler(
            AutomaticMergeSwitchRepository switches, Approvers approvers, Clock clock) {
        this.switches = switches;
        this.approvers = approvers;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ResumeAutomaticMergingCommand command) {
        // As for what weakens a project.
        if (!approvers.isOperator(command.actor())
                || !approvers.rolesOf(command.actor()).contains(Approvers.SECURITY)) {
            return refuse(MergeRejection.MAY_NOT_LIFT);
        }
        if (command.reason() == null || command.reason().isBlank()) {
            return refuse(MergeRejection.NO_REASON);
        }
        var latest = switches.latest().filter(AutomaticMergeSwitch::stopped);
        if (latest.isPresent()
                && !switches.add(latest.get().lift(command.actor(), command.reason().strip(), clock.instant()))) {
            return refuse(MergeRejection.OUTDATED);
        }
        return DomainCommandResponse.successResponse(command.actor());
    }

    private static DomainCommandResponse refuse(MergeRejection rejection) {
        return DomainCommandResponse.failResponse(MergeRefusal.of(rejection));
    }
}
