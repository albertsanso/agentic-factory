package dev.asf.governance.core.application.findautomaticmerging;

import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.governance.core.SwitchDetails;
import dev.asf.governance.core.domain.port.AutomaticMergeSwitchRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAutomaticMergingQueryHandler
        extends DomainQueryHandler<FindAutomaticMergingQuery, SwitchDetails> {

    private final AutomaticMergeSwitchRepository switches;
    private final Approvers approvers;
    private final Projects projects;

    public FindAutomaticMergingQueryHandler(
            AutomaticMergeSwitchRepository switches, Approvers approvers, Projects projects) {
        this.switches = switches;
        this.approvers = approvers;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<SwitchDetails> handle(FindAutomaticMergingQuery query) {
        // Operators and auditors see every project.
        var everything = query.user() == null
                || projects.accessOf(query.user()).every()
                || approvers.rolesOf(query.user()).contains(Approvers.SECURITY);
        return switches.latest()
                .map(last -> everything
                        ? new SwitchDetails(last.stopped(), last.actor(), last.switchedAt(), last.reason())
                        : new SwitchDetails(last.stopped(), null, null, null))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
