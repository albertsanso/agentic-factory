package dev.asf.workmanagement.core.application.requestdiagnosis;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * A diagnosis of a failed build: of the pull request {@code pullRequest}, which a person asks for, or of the watched
 * {@code branch}, which the factory asks for itself, with the work item {@code id} that follows from the event.
 * Answers with the ID of the work item.
 */
public class RequestDiagnosisCommand extends DomainCommand {

    /** The requester of a diagnosis that no person asked for. */
    public static final String FACTORY = "factory";

    private final WorkItemId id;
    private final String channel;
    private final String requester;
    private final String repository;
    private final Integer pullRequest;
    private final String commit;
    private final String branch;
    private final String sinceCommit;

    private RequestDiagnosisCommand(
            WorkItemId id,
            String channel,
            String requester,
            String repository,
            Integer pullRequest,
            String commit,
            String branch,
            String sinceCommit) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.id = id;
        this.channel = channel;
        this.requester = requester;
        this.repository = repository;
        this.pullRequest = pullRequest;
        this.commit = commit;
        this.branch = branch;
        this.sinceCommit = sinceCommit;
    }

    public static RequestDiagnosisCommand ofPullRequest(
            String channel, String requester, String repository, int pullRequest) {
        return new RequestDiagnosisCommand(null, channel, requester, repository, pullRequest, null, null, null);
    }

    public static RequestDiagnosisCommand ofBranch(
            WorkItemId id, String repository, String branch, String commit, String sinceCommit) {
        return new RequestDiagnosisCommand(id, "watch", FACTORY, repository, null, commit, branch, sinceCommit);
    }

    public WorkItemId id() {
        return id;
    }

    public String channel() {
        return channel;
    }

    public String requester() {
        return requester;
    }

    public String repository() {
        return repository;
    }

    public Integer pullRequest() {
        return pullRequest;
    }

    public String commit() {
        return commit;
    }

    public String branch() {
        return branch;
    }

    public String sinceCommit() {
        return sinceCommit;
    }
}
