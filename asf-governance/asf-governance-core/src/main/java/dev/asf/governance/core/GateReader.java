package dev.asf.governance.core;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Shows gates to a person: with the work item, who wrote the change, and whether this person can decide now. */
public class GateReader {

    private final Approvers approvers;
    private final WorkItemApi workItems;
    private final ChangeDeliveryApi delivery;
    private final RiskAssessmentRepository assessments;

    public GateReader(
            Approvers approvers,
            WorkItemApi workItems,
            ChangeDeliveryApi delivery,
            RiskAssessmentRepository assessments) {
        this.approvers = approvers;
        this.workItems = workItems;
        this.delivery = delivery;
        this.assessments = assessments;
    }

    public GateDetails show(Gate gate, String user) {
        return details(gate, user, authors(gate));
    }

    /** Empty if {@code user}, who sees the projects of {@code access}, cannot decide the gate now. */
    public Optional<GateDetails> showDecidable(Gate gate, String user, ProjectAccess access) {
        // Also a requester who is no longer a member decides nothing.
        if (!access.allows(workItems.find(gate.workItemId()).orElseThrow().project())) {
            return Optional.empty();
        }
        var roles = approvers.rolesOf(user, gate.workItemId());
        var login = approvers.loginOf(user);
        // The authors are looked up only for a gate that nothing else keeps from the user.
        if (!gate.canDecide(user, roles, login, Set.of())) {
            return Optional.empty();
        }
        var authors = authors(gate);
        return gate.canDecide(user, roles, login, Set.copyOf(authors))
                ? Optional.of(details(gate, user, authors))
                : Optional.empty();
    }

    /** Those who committed to the change; a specification has none, whatever the branch of the work item holds. */
    private List<String> authors(Gate gate) {
        return gate.subject() == GateSubject.CHANGE ? delivery.authors(gate.workItemId()) : List.of();
    }

    private GateDetails details(Gate gate, String user, List<String> authors) {
        return GateDetails.from(
                gate,
                workItems.find(gate.workItemId()).orElseThrow(),
                assessments.find(gate.runId()).map(RiskAssessment::policyVersion).orElse(null),
                authors,
                gate.decidableBy(user, approvers.rolesOf(user, gate.workItemId()), approvers.loginOf(user), Set.copyOf(authors)));
    }
}
