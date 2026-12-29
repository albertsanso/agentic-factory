package dev.asf.changedelivery.core.domain.event;

import java.time.ZonedDateTime;
import java.util.List;
import org.albertsanso.commons.event.DomainEvent;

/** The failed jobs of a build are run again. */
public class BuildRepeatedEvent extends DomainEvent {

    private final String github;
    private final String commit;
    private final List<String> checks;

    private BuildRepeatedEvent(String github, String commit, List<String> checks) {
        super(ZonedDateTime.now(), github + "@" + commit);
        this.github = github;
        this.commit = commit;
        this.checks = List.copyOf(checks);
    }

    public static BuildRepeatedEvent of(String github, String commit, List<String> checks) {
        return new BuildRepeatedEvent(github, commit, checks);
    }

    public String github() {
        return github;
    }

    public String commit() {
        return commit;
    }

    public List<String> checks() {
        return checks;
    }
}
