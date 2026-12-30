package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ReleaseBuild;
import dev.asf.changedelivery.core.domain.model.ReleaseBuild.State;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import java.util.List;

/** The build of a commit of a release, judged by {@link BuildJudge}: a flaky one passed. */
public class ReleaseBuilds {

    private final SourceHost host;
    private final BuildJudge judge;

    public ReleaseBuilds(SourceHost host, BuildJudge judge) {
        this.host = host;
        this.judge = judge;
    }

    public ReleaseBuild of(Credential credential, DeliveryTarget target, String commit) {
        var judged = judge.judge(credential, target, commit, SourceHost.LogSize.FEEDBACK, true);
        return switch (judged.outcome()) {
            case PASSED, FLAKY -> new ReleaseBuild(State.PASSED, List.of());
            case RUNNING, REPEATING -> new ReleaseBuild(State.RUNNING, List.of());
            case BROKEN -> new ReleaseBuild(
                    State.BROKEN, judged.failed().stream().map(SourceHost.Check::name).toList());
            case UNDECIDED -> undecided(credential, target, commit);
        };
    }

    /** Nothing ran, or something was cancelled or did not run again. */
    private ReleaseBuild undecided(Credential credential, DeliveryTarget target, String commit) {
        var checks = host.checks(credential, target.github(), commit, SourceHost.LogSize.FEEDBACK).stream()
                .filter(check -> target.checks().isEmpty() || target.checks().contains(check.name()))
                .toList();
        if (checks.isEmpty()) {
            return new ReleaseBuild(State.NONE, List.of());
        }
        return new ReleaseBuild(
                State.BROKEN,
                checks.stream().filter(SourceHost.Check::cancelled).map(SourceHost.Check::name).toList());
    }
}
