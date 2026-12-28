package dev.asf.channels.core.application.opendecision;

import dev.asf.channels.core.DecisionOpening;
import dev.asf.channels.core.NoticeText;
import dev.asf.channels.core.domain.port.Contacts;
import dev.asf.governance.api.GateDecisions;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class OpenDecisionQueryHandler extends DomainQueryHandler<OpenDecisionQuery, DecisionOpening> {

    static final String UNKNOWN_ACCOUNT = "This account is not known to the factory.";
    static final String NOTHING_TO_DECIDE = "There is nothing here for you to decide.";

    private final Contacts contacts;
    private final GateDecisions gates;
    private final WorkItemApi workItems;
    private final NoticeText text;

    public OpenDecisionQueryHandler(Contacts contacts, GateDecisions gates, WorkItemApi workItems, NoticeText text) {
        this.contacts = contacts;
        this.gates = gates;
        this.workItems = workItems;
        this.text = text;
    }

    @Override
    public DomainQueryResponse<DecisionOpening> handle(OpenDecisionQuery query) {
        var contact = contacts.ofAccount(query.account()).orElse(null);
        if (contact == null) {
            return DomainQueryResponse.sucessResponse(new DecisionOpening.Refused(UNKNOWN_ACCOUNT));
        }
        var roles = gates.deciders(query.gateId(), List.of(contact.user())).get(contact.user());
        var gate = gates.find(query.gateId()).orElse(null);
        if (roles == null || gate == null) {
            return DomainQueryResponse.sucessResponse(new DecisionOpening.Refused(NOTHING_TO_DECIDE));
        }
        var work = workItems.find(gate.workItemId()).orElseThrow();
        return DomainQueryResponse.sucessResponse(new DecisionOpening.Dialog(
                gate.id(),
                NoticeText.title(work),
                gate.tier().level(),
                gate.attention(),
                text.link(work.id()),
                roles.stream().sorted().toList()));
    }
}
