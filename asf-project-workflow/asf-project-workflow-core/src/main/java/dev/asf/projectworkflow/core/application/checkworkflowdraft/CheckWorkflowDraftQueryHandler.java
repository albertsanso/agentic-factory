package dev.asf.projectworkflow.core.application.checkworkflowdraft;

import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.core.DraftCheckResult;
import dev.asf.projectworkflow.core.DraftChecks;
import dev.asf.projectworkflow.core.WorkflowRefusal;
import dev.asf.projectworkflow.core.domain.port.WorkflowDraftRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class CheckWorkflowDraftQueryHandler extends DomainQueryHandler<CheckWorkflowDraftQuery, DraftCheckResult> {

    private final WorkflowDraftRepository drafts;
    private final DraftChecks checks;

    public CheckWorkflowDraftQueryHandler(WorkflowDraftRepository drafts, DraftChecks checks) {
        this.drafts = drafts;
        this.checks = checks;
    }

    @Override
    public DomainQueryResponse<DraftCheckResult> handle(CheckWorkflowDraftQuery query) {
        return DomainQueryResponse.sucessResponse(result(query.name()));
    }

    private DraftCheckResult result(String name) {
        var draft = drafts.find(name);
        if (draft.isEmpty()) {
            return new DraftCheckResult(null, new WorkflowRefusal(
                    WorkflowRefusal.Reason.UNKNOWN, "There is no draft of a workflow '%s'".formatted(name)));
        }
        try {
            return new DraftCheckResult(checks.check(draft.get()), null);
        } catch (SandboxException e) {
            return new DraftCheckResult(null, new WorkflowRefusal(
                    WorkflowRefusal.Reason.UNAVAILABLE,
                    "The repositories cannot be checked at the moment. Try again later."));
        }
    }
}
