package dev.asf.changedelivery.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The comment is on the pull request or the commit. */
public class DiagnosisPostedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final String repository;
    private final String commit;
    private final String url;
    private final Integer number;
    private final boolean flaky;
    private final String author;

    private DiagnosisPostedEvent(
            WorkItemId workItemId,
            RunId runId,
            String repository,
            String commit,
            String url,
            Integer number,
            boolean flaky,
            String author) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.repository = repository;
        this.commit = commit;
        this.url = url;
        this.number = number;
        this.flaky = flaky;
        this.author = author;
    }

    public static DiagnosisPostedEvent of(
            WorkItemId workItemId,
            RunId runId,
            String repository,
            String commit,
            String url,
            Integer number,
            boolean flaky,
            String author) {
        return new DiagnosisPostedEvent(workItemId, runId, repository, commit, url, number, flaky, author);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    /** Null for a flaky build, which no agent looked at. */
    public RunId runId() {
        return runId;
    }

    public String repository() {
        return repository;
    }

    public String commit() {
        return commit;
    }

    public String url() {
        return url;
    }

    /** Null for a branch. */
    public Integer number() {
        return number;
    }

    public boolean flaky() {
        return flaky;
    }

    public String author() {
        return author;
    }
}
