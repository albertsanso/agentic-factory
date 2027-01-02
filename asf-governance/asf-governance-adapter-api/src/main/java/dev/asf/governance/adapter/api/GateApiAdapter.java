package dev.asf.governance.adapter.api;

import dev.asf.governance.core.GateOutline;
import dev.asf.governance.core.application.findgateoutline.FindGateOutlineQuery;
import dev.asf.governance.core.application.openactiongate.OpenActionGateCommand;
import dev.asf.governance.core.domain.model.GateStatus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import dev.asf.governance.api.GateApi;
import dev.asf.governance.core.application.assessrisk.AssessRiskCommand;
import dev.asf.governance.core.application.opengate.OpenGateCommand;
import dev.asf.governance.core.application.withdrawgates.WithdrawGatesCommand;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;

/** Serves {@link GateApi} to other contexts in the same process. */
public class GateApiAdapter implements GateApi {

    private final CommandBus commands;

    private final QueryBus queries;

    public GateApiAdapter(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @Override
    public void openAction(UUID gateId, WorkItemId workItemId, String stage, RunId runId, ProposedAction action) {
        push(new OpenActionGateCommand(
                gateId, workItemId, stage, runId, action.digest(), action.role(), action.title(), action.action(),
                action.report(), action.agentRole()));
    }

    @Override
    public boolean approved(UUID gateId) {
        DomainQueryResponse<GateOutline> response = queries.push(new FindGateOutlineQuery(gateId));
        return response.isSuccess() && response.getResponse().status() == GateStatus.APPROVED;
    }

    @Override
    public Assessment assess(WorkItemId workItemId, RunId runId) {
        var assessment = (RiskAssessment) push(new AssessRiskCommand(workItemId, runId));
        return new Assessment(assessment.tier(), assessment.requiredRoles());
    }

    @Override
    public void open(UUID gateId, WorkItemId workItemId, String stage, RunId runId, List<String> roles) {
        push(new OpenGateCommand(gateId, workItemId, stage, runId, roles));
    }

    @Override
    public void withdraw(WorkItemId workItemId) {
        push(new WithdrawGatesCommand(workItemId));
    }

    private Object push(DomainCommand command) {
        var response = commands.push(command);
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return response.getResponse();
    }
}
