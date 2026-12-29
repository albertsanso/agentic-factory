package dev.asf.changedelivery.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A watched branch passed before, or was never looked at, and is broken now. */
public class BaseBranchBrokenEvent extends DomainEvent {

    private final String repository;
    private final String branch;
    private final String commit;
    private final String lastPassed;

    private BaseBranchBrokenEvent(String repository, String branch, String commit, String lastPassed) {
        super(ZonedDateTime.now(), repository);
        this.repository = repository;
        this.branch = branch;
        this.commit = commit;
        this.lastPassed = lastPassed;
    }

    public static BaseBranchBrokenEvent of(String repository, String branch, String commit, String lastPassed) {
        return new BaseBranchBrokenEvent(repository, branch, commit, lastPassed);
    }

    public String repository() {
        return repository;
    }

    public String branch() {
        return branch;
    }

    public String commit() {
        return commit;
    }

    public String lastPassed() {
        return lastPassed;
    }
}
