package dev.asf.changedelivery.core.application.checkbranch;

import dev.asf.changedelivery.core.BuildJudge;
import dev.asf.changedelivery.core.domain.model.WatchedBranch;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.WatchedBranchRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Follows one commit of the branch until it is judged. A failure of the platform leaves everything as it was; the
 * next look tries again.
 */
public class CheckBranchCommandHandler extends DomainCommandHandler<CheckBranchCommand> {

    /** A job on GitHub ends within this time. */
    static final Duration ENDS_WITHIN = Duration.ofHours(6);

    private final WatchedBranchRepository branches;
    private final DeliveryTargets targets;
    private final SourceHost host;
    private final BuildJudge judge;
    private final Clock clock;

    public CheckBranchCommandHandler(
            WatchedBranchRepository branches,
            DeliveryTargets targets,
            SourceHost host,
            BuildJudge judge,
            Clock clock) {
        this.branches = branches;
        this.targets = targets;
        this.host = host;
        this.judge = judge;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(CheckBranchCommand command) {
        branches.exclusively(command.repository(), () -> check(command.repository()));
        return DomainCommandResponse.successResponse(command.repository());
    }

    private void check(String repository) {
        var target = targets.find(repository).orElse(null);
        if (target == null || !target.watchBuilds()) {
            return;
        }
        var github = target.github();
        var credential = host.credential(github);
        var name = target.base() != null ? target.base() : host.defaultBranch(credential, github);
        var watched = branches.find(repository).orElseGet(() -> WatchedBranch.of(repository, name));
        watched.rename(name);
        var head = host.branchHead(credential, github, name);
        var now = clock.instant();
        if (watched.commit() == null) {
            watched.follow(head, now);
        }
        // A commit that passed is not read again.
        if (!(head.equals(watched.commit()) && head.equals(watched.lastPassed()))) {
            var judged = judge.judge(credential, target, watched.commit(), SourceHost.LogSize.FEEDBACK, true);
            var moveOn = switch (judged.outcome()) {
                case PASSED, FLAKY -> {
                    watched.passed();
                    yield true;
                }
                case BROKEN -> {
                    watched.broken();
                    yield true;
                }
                case UNDECIDED -> true;
                case RUNNING -> !now.isBefore(watched.since().plus(ENDS_WITHIN));
                case REPEATING -> false;
            };
            if (moveOn) {
                watched.follow(head, now);
            }
        }
        branches.save(watched);
    }
}
