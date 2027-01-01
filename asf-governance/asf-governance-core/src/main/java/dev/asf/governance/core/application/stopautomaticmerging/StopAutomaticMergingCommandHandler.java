package dev.asf.governance.core.application.stopautomaticmerging;

import dev.asf.governance.core.MergeRefusal;
import dev.asf.governance.core.MergeRejection;
import dev.asf.governance.core.domain.model.AutomaticMergeSwitch;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.AutomaticMergeSwitchRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class StopAutomaticMergingCommandHandler extends DomainCommandHandler<StopAutomaticMergingCommand> {

    private final AutomaticMergeSwitchRepository switches;
    private final Approvers approvers;
    private final Clock clock;

    public StopAutomaticMergingCommandHandler(
            AutomaticMergeSwitchRepository switches, Approvers approvers, Clock clock) {
        this.switches = switches;
        this.approvers = approvers;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StopAutomaticMergingCommand command) {
        if (!approvers.isOperator(command.actor())
                && !approvers.rolesOf(command.actor()).contains(Approvers.SECURITY)) {
            return DomainCommandResponse.failResponse(MergeRefusal.of(MergeRejection.NOT_ALLOWED));
        }
        // Stopping must not fail because somebody else was at the switch: look again until it is stopped.
        while (true) {
            var latest = switches.latest();
            if (latest.filter(AutomaticMergeSwitch::stopped).isPresent()
                    || switches.add(AutomaticMergeSwitch.stop(
                            latest.map(AutomaticMergeSwitch::sequence).orElse(0) + 1,
                            command.actor(),
                            clock.instant()))) {
                return DomainCommandResponse.successResponse(command.actor());
            }
        }
    }
}
