package dev.asf.changedelivery.core.application.opendiagnosis;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Records a requested diagnosis: of the pull request {@code number} with its {@code url}, or, without one, of
 * {@code branch}. Fails with the work item of another diagnosis of the same that has not ended.
 */
public class OpenDiagnosisCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String repository;
    private final String commit;
    private final Integer number;
    private final String url;
    private final String branch;
    private final String sinceCommit;

    public OpenDiagnosisCommand(
            WorkItemId workItemId,
            String repository,
            String commit,
            Integer number,
            String url,
            String branch,
            String sinceCommit) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.repository = repository;
        this.commit = commit;
        this.number = number;
        this.url = url;
        this.branch = branch;
        this.sinceCommit = sinceCommit;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String repository() {
        return repository;
    }

    public String commit() {
        return commit;
    }

    public Integer number() {
        return number;
    }

    public String url() {
        return url;
    }

    public String branch() {
        return branch;
    }

    public String sinceCommit() {
        return sinceCommit;
    }
}
