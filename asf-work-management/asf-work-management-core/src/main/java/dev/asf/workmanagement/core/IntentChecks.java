package dev.asf.workmanagement.core;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.IntentRejection.RepositoriesUnavailable;
import dev.asf.workmanagement.core.IntentRejection.UnknownRepository;
import dev.asf.workmanagement.core.IntentRejection.UrgentReasonMissing;

/** What an intent needs to be accepted, wherever it comes from. */
public final class IntentChecks {

    /** Exactly one of the two is null. */
    public record Result(ProjectView project, IntentRejection rejection) {}

    private IntentChecks() {}

    public static Result check(
            SandboxApi sandboxes, Projects projects, String requester, String repository, String urgentReason) {
        try {
            if (!sandboxes.repositories().contains(repository)) {
                return refused(new UnknownRepository(repository));
            }
        } catch (SandboxException e) {
            return refused(new RepositoriesUnavailable());
        }
        var project = projects.ofRepository(repository);
        // The same answer as for a repository that does not exist.
        if (!projects.accessOf(requester).allows(project.key())) {
            return refused(new UnknownRepository(repository));
        }
        if (project.iterations() != null
                && project.iterations().required()
                && (urgentReason == null || urgentReason.isBlank())) {
            return refused(new UrgentReasonMissing(project.key()));
        }
        return new Result(project, null);
    }

    private static Result refused(IntentRejection rejection) {
        return new Result(null, rejection);
    }
}
