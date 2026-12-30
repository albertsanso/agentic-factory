package dev.asf.changedelivery.core.application.statestatement;

import dev.asf.changedelivery.core.ReleaseReader;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.Releases;
import dev.asf.changedelivery.core.domain.model.OpenPoint;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.Statement;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** A statement covers only points that are open and that a statement can close. */
public class StateStatementCommandHandler extends DomainCommandHandler<StateStatementCommand> {

    private final ReleaseRepository releases;
    private final ReleaseReader reader;
    private final Clock clock;

    public StateStatementCommandHandler(ReleaseRepository releases, ReleaseReader reader, Clock clock) {
        this.releases = releases;
        this.reader = reader;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StateStatementCommand command) {
        var release = Releases.read(releases, command.project(), command.number(), command.revision());
        if (release.state() != ReleaseState.DRAFT) {
            throw ReleaseRefusedException.conflict("Only a draft takes statements: take it back first");
        }
        var statable = reader.of(release).openPoints().stream()
                .filter(point -> point.kind().statable())
                .map(OpenPoint::key)
                .collect(Collectors.toSet());
        var covers = command.covers() == null ? List.<String>of() : command.covers().stream().distinct().toList();
        covers.stream().filter(key -> !statable.contains(key)).findFirst().ifPresent(key -> {
            throw ReleaseRefusedException.invalid("'%s' is no open point that a statement closes".formatted(key));
        });
        Statement statement;
        try {
            statement = new Statement(
                    UUID.randomUUID(), command.person(), clock.instant(), command.text(), covers);
        } catch (IllegalArgumentException e) {
            throw ReleaseRefusedException.invalid(e.getMessage());
        }
        release.state(statement);
        Releases.store(releases, release);
        return DomainCommandResponse.successResponse(release.number());
    }
}
