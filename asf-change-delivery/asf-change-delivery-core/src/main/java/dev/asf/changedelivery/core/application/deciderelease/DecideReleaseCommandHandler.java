package dev.asf.changedelivery.core.application.deciderelease;

import dev.asf.changedelivery.core.ReleaseDigest;
import dev.asf.changedelivery.core.ReleaseEvidence;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.SignOff;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.projectworkflow.api.Projects;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Who has the role is asked at this moment, as at a gate. Two decisions at the same time are both taken: the one that
 * comes second reads the release again, so that nobody has to sign twice.
 */
public class DecideReleaseCommandHandler extends DomainCommandHandler<DecideReleaseCommand> {

    private static final int ATTEMPTS = 5;

    private final ReleaseRepository releases;
    private final ReleaseEvidence evidence;
    private final Projects projects;
    private final Clock clock;

    public DecideReleaseCommandHandler(
            ReleaseRepository releases, ReleaseEvidence evidence, Projects projects, Clock clock) {
        this.releases = releases;
        this.evidence = evidence;
        this.projects = projects;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(DecideReleaseCommand command) {
        if (!command.approved() && (command.comment() == null || command.comment().isBlank())) {
            throw ReleaseRefusedException.invalid("Say why you refuse the release");
        }
        for (var attempt = 0; attempt < ATTEMPTS; attempt++) {
            var release = releases.find(command.project(), command.number())
                    .orElseThrow(() -> new ReleaseRefusedException(
                            ReleaseRefusedException.Reason.NOT_FOUND,
                            "There is no release " + command.number()));
            if (!projects.approverRolesOf(command.person(), command.project()).contains(command.role())) {
                throw ReleaseRefusedException.forbidden(
                        "You do not have the role '%s' in this project".formatted(command.role()));
            }
            if (release.state() != ReleaseState.IN_SIGN_OFF) {
                throw ReleaseRefusedException.conflict("This release does not wait for its sign-off");
            }
            var submitted = release.submission().orElseThrow().digest();
            if (!submitted.equals(command.digest())
                    || !submitted.equals(ReleaseDigest.of(release, evidence.of(release), null))) {
                throw ReleaseRefusedException.conflict("The release is not what you saw: read it again");
            }
            release.decide(new SignOff(
                    command.role(),
                    command.person(),
                    command.approved(),
                    command.comment(),
                    clock.instant(),
                    command.approved() && command.signed() ? "I approve this release as " + command.role() : null));
            if (releases.update(release)) {
                return DomainCommandResponse.successResponse(release.number());
            }
        }
        throw ReleaseRefusedException.conflict("The release changes all the time: try again");
    }
}
