package dev.asf.changedelivery.core.domain.event;

import dev.asf.changedelivery.core.domain.model.BuildState;
import java.time.ZonedDateTime;
import java.util.List;
import org.albertsanso.commons.event.DomainEvent;

/** A failed build was judged flaky or broken. */
public class BuildJudgedEvent extends DomainEvent {

    private final String github;
    private final String commit;
    private final BuildState state;
    private final boolean repeated;
    private final List<String> checks;

    private BuildJudgedEvent(String github, String commit, BuildState state, boolean repeated, List<String> checks) {
        super(ZonedDateTime.now(), github + "@" + commit);
        this.github = github;
        this.commit = commit;
        this.state = state;
        this.repeated = repeated;
        this.checks = List.copyOf(checks);
    }

    public static BuildJudgedEvent of(
            String github, String commit, BuildState state, boolean repeated, List<String> checks) {
        return new BuildJudgedEvent(github, commit, state, repeated, checks);
    }

    public String github() {
        return github;
    }

    public String commit() {
        return commit;
    }

    public BuildState state() {
        return state;
    }

    public boolean repeated() {
        return repeated;
    }

    public List<String> checks() {
        return checks;
    }
}
