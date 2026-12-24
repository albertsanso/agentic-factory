package dev.asf.workmanagement.core.application.requesttests;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.quality.api.CoverageSupport;
import dev.asf.workmanagement.core.TestsRejection;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import java.util.Arrays;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Checks the request at once, so that the caller learns of a mistake. A refusal creates nothing. Whether the
 * repository has the path is not known here: an agent looks.
 */
public class RequestTestsCommandHandler extends DomainCommandHandler<RequestTestsCommand> {

    private static final int MAX_PATH = 200;

    private final WorkItemRepository repository;
    private final SandboxApi sandboxes;
    private final Projects projects;
    private final Workflows workflows;
    private final CoverageSupport coverage;
    private final Clock clock;

    public RequestTestsCommandHandler(
            WorkItemRepository repository,
            SandboxApi sandboxes,
            Projects projects,
            Workflows workflows,
            CoverageSupport coverage,
            Clock clock) {
        this.repository = repository;
        this.sandboxes = sandboxes;
        this.projects = projects;
        this.workflows = workflows;
        this.coverage = coverage;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestTestsCommand command) {
        var path = command.path();
        if (path.isBlank() || path.length() > MAX_PATH || path.startsWith("/")
                || path.chars().anyMatch(Character::isISOControl)
                || Arrays.asList(path.split("/")).contains("..")) {
            return refused(new TestsRejection.Invalid(
                    "path: must be a relative path inside the repository, without '..' or control characters, of at "
                            + "most %d characters".formatted(MAX_PATH)));
        }
        var name = command.repository();
        try {
            if (!sandboxes.repositories().contains(name)) {
                return refused(notConfigured(name));
            }
        } catch (SandboxException e) {
            return refused(new TestsRejection.Unavailable());
        }
        var project = projects.ofRepository(name).key();
        // The same answer as for a repository that does not exist.
        if (!projects.accessOf(command.requester()).allows(project)) {
            return refused(notConfigured(name));
        }
        var workflow = workflows.current(WorkKind.TESTS).orElse(null);
        if (workflow == null) {
            return refused(new TestsRejection.Refused(
                    "Tests cannot be requested: no workflow for them is configured."));
        }
        if (!coverage.measures(name)) {
            return refused(new TestsRejection.Refused(
                    "The coverage of the repository '%s' cannot be measured: set asf.sandbox.repositories.%s.coverage."
                            .formatted(name, name)));
        }
        var notes = command.notes() == null ? "" : command.notes().strip();
        var intent = Intent.createNew(
                command.channel(),
                command.requester(),
                name,
                "Raise the test coverage of " + path + (notes.isEmpty() ? "" : "\n\n" + notes),
                clock.instant());
        var workItem = WorkItem.createNew(intent, project, workflow.ref());
        repository.create(intent, workItem);
        return DomainCommandResponse.successResponse(workItem.id());
    }

    private static TestsRejection notConfigured(String repository) {
        return new TestsRejection.Invalid("repository: '%s' is not configured".formatted(repository));
    }

    private static DomainCommandResponse refused(TestsRejection rejection) {
        return DomainCommandResponse.failResponse(rejection);
    }
}
