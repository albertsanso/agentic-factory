package dev.asf.operations.core.application.approverunbook;

import dev.asf.operations.core.RunbookRejection;
import dev.asf.operations.core.RunbookRejection.Kind;
import dev.asf.operations.core.domain.port.RunbookRepository;
import dev.asf.projectworkflow.api.Projects;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ApproveRunbookCommandHandler extends DomainCommandHandler<ApproveRunbookCommand> {

    private static final String SECURITY = "security";

    private final RunbookRepository runbooks;
    private final Projects projects;
    private final Clock clock;

    public ApproveRunbookCommandHandler(RunbookRepository runbooks, Projects projects, Clock clock) {
        this.runbooks = runbooks;
        this.projects = projects;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ApproveRunbookCommand command) {
        var runbook = runbooks.find(command.runbook(), command.version()).orElse(null);
        var project = runbook == null ? null : projects.ofRepository(runbook.repository()).key();
        if (runbook == null || !projects.accessOf(command.person()).allows(project)) {
            return refuse(Kind.UNKNOWN, "There is no runbook %s@%s".formatted(command.runbook(), command.version()));
        }
        if (!projects.approverRolesOf(command.person(), project).contains(SECURITY)) {
            return refuse(Kind.NOT_ALLOWED, "Only a person with the approver role 'security' can approve a runbook");
        }
        if (command.reason() == null || command.reason().isBlank() || command.reason().length() > 2_000) {
            return refuse(Kind.INCOMPLETE, "An approval needs a reason of at most 2000 characters");
        }
        if (!runbook.digest().equals(command.digest())) {
            return refuse(Kind.CHANGED, "An approval names the digest of the version that was read");
        }
        runbook.approve(command.person(), command.reason(), clock.instant());
        runbooks.approve(runbook);
        return DomainCommandResponse.successResponse(null);
    }

    private static DomainCommandResponse refuse(Kind kind, String message) {
        return DomainCommandResponse.failResponse(new RunbookRejection(kind, message));
    }
}
