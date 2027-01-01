package dev.asf.issuetracking.core.application.forgetfirstlooks;

import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ForgetFirstLooksCommandHandler extends DomainCommandHandler<ForgetFirstLooksCommand> {

    private final TrackedIssueRepository issues;

    public ForgetFirstLooksCommandHandler(TrackedIssueRepository issues) {
        this.issues = issues;
    }

    @Override
    public DomainCommandResponse handle(ForgetFirstLooksCommand command) {
        issues.forgetFirstLooks(command.configured());
        return DomainCommandResponse.successResponse(null);
    }
}
