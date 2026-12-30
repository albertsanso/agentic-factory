package dev.asf.changedelivery.core.application.withdrawstatement;

import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.Releases;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class WithdrawStatementCommandHandler extends DomainCommandHandler<WithdrawStatementCommand> {

    private final ReleaseRepository releases;

    public WithdrawStatementCommandHandler(ReleaseRepository releases) {
        this.releases = releases;
    }

    @Override
    public DomainCommandResponse handle(WithdrawStatementCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        if (!release.withdrawStatement(command.statement(), command.person())) {
            throw ReleaseRefusedException.conflict("The draft has no such statement");
        }
        Releases.store(releases, release);
        return DomainCommandResponse.successResponse(release.number());
    }
}
