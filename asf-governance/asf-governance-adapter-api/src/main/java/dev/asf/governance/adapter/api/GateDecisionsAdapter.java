package dev.asf.governance.adapter.api;

import dev.asf.governance.api.GateDecisions;
import dev.asf.governance.core.GateOutline;
import dev.asf.governance.core.GateRejection;
import dev.asf.governance.core.OpenGate;
import dev.asf.governance.core.application.findopengate.FindOpenGateQuery;
import dev.asf.platform.kernel.WorkItemId;
import org.albertsanso.commons.query.DomainQueryResponse;
import dev.asf.governance.core.application.approvegate.ApproveGateCommand;
import dev.asf.governance.core.application.checkgateaccess.CheckGateAccessQuery;
import dev.asf.governance.core.application.findgatedeciders.FindGateDecidersQuery;
import dev.asf.governance.core.application.findgateoutline.FindGateOutlineQuery;
import dev.asf.governance.core.application.requestgatechanges.RequestGateChangesCommand;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link GateDecisions} to other contexts in the same process. */
public class GateDecisionsAdapter implements GateDecisions {

    private final CommandBus commands;
    private final QueryBus queries;

    public GateDecisionsAdapter(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @Override
    public Optional<Gate> find(UUID gateId) {
        var response = queries.push(new FindGateOutlineQuery(gateId));
        if (!response.isSuccess()) {
            return Optional.empty();
        }
        var gate = (GateOutline) response.getResponse();
        return Optional.of(new Gate(
                gate.id(),
                gate.workItemId(),
                gate.stage(),
                Subject.valueOf(gate.subject().name()),
                gate.tier(),
                gate.changeDigest(),
                gate.openedAt(),
                Status.valueOf(gate.status().name()),
                gate.decisions().stream()
                        .map(decision -> new Decision(
                                decision.role(), decision.approver(), decision.approved(), decision.decidedAt()))
                        .toList(),
                gate.attention(),
                gate.needsSignature(),
                gate.action()));
    }

    @Override
    public Optional<Gate> openGate(WorkItemId workItemId) {
        DomainQueryResponse<OpenGate> response = queries.push(new FindOpenGateQuery(workItemId));
        return response.isSuccess() ? find(response.getResponse().id()) : Optional.empty();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Set<String>> deciders(UUID gateId, Collection<String> users) {
        var response = queries.push(new FindGateDecidersQuery(gateId, users));
        var deciders = (Map<String, SortedSet<String>>) (Map<String, ?>) response.getResponse();
        return Collections.unmodifiableMap(new LinkedHashMap<String, Set<String>>(deciders));
    }

    @Override
    public Outcome approve(UUID gateId, String approver, String role, String change) {
        return decide(gateId, approver, new ApproveGateCommand(gateId, approver, role, change));
    }

    @Override
    public Outcome requestChanges(UUID gateId, String approver, String role, String change, String comment) {
        return decide(gateId, approver, new RequestGateChangesCommand(gateId, approver, role, change, comment));
    }

    /** Without access to the project, the gate does not exist. */
    private Outcome decide(UUID gateId, String approver, DomainCommand command) {
        if (!Boolean.TRUE.equals(queries.push(new CheckGateAccessQuery(gateId, approver)).getResponse())) {
            return new Outcome(GateRejection.NOT_FOUND.message());
        }
        var response = commands.push(command);
        if (response.isSuccess()) {
            return Outcome.RECORDED;
        }
        if (response.getResponse() instanceof GateRejection rejection) {
            return new Outcome(rejection.message());
        }
        throw new IllegalStateException(String.valueOf(response.getResponse()));
    }
}
