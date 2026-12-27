package dev.asf.preview.core.application.findpreview;

import dev.asf.governance.api.GateRecords;
import dev.asf.preview.core.PreviewDetails;
import dev.asf.preview.core.domain.model.Generation;
import dev.asf.preview.core.domain.model.Preview;
import dev.asf.preview.core.domain.port.PreviewAddresses;
import dev.asf.preview.core.domain.port.PreviewRepository;
import dev.asf.preview.core.domain.port.PreviewRules;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemView;
import java.util.Objects;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPreviewQueryHandler extends DomainQueryHandler<FindPreviewQuery, PreviewDetails> {

    private final PreviewRepository previews;
    private final PreviewAddresses addresses;
    private final PreviewRules rules;
    private final WorkItemApi workItems;
    private final GateRecords gates;

    public FindPreviewQueryHandler(
            PreviewRepository previews,
            PreviewAddresses addresses,
            PreviewRules rules,
            WorkItemApi workItems,
            GateRecords gates) {
        this.previews = previews;
        this.addresses = addresses;
        this.rules = rules;
        this.workItems = workItems;
        this.gates = gates;
    }

    @Override
    public DomainQueryResponse<PreviewDetails> handle(FindPreviewQuery query) {
        var workItem = workItems.find(query.workItemId()).orElse(null);
        if (workItem == null) {
            return DomainQueryResponse.failResponse(null);
        }
        var startable = startable(workItem);
        return DomainQueryResponse.sucessResponse(previews.findLatest(query.workItemId())
                .map(preview -> details(preview, startable))
                .orElseGet(() -> new PreviewDetails(
                        startable, null, null, null, null, null, null, null, null, null)));
    }

    /** Cheap, as pages ask again and again: what a start would still refuse, it says when asked. */
    private boolean startable(WorkItemView workItem) {
        if (rules.of(workItem.repository()).isEmpty() || addresses.of(workItem.id()).isEmpty()) {
            return false;
        }
        return switch (workItem.status()) {
            case IN_REVIEW -> true;
            case AWAITING_APPROVAL -> gates.openGate(workItem.id()).filter(GateRecords.OpenGate::aboutChange).isPresent();
            default -> false;
        };
    }

    private PreviewDetails details(Preview preview, boolean startable) {
        var answering = preview.answering().orElse(null);
        var latest = preview.latest();
        var shown = answering != null ? answering : latest;
        var next = answering != null && latest.number() != answering.number() && !latest.removal()
                ? latest.version().label()
                : null;
        var output = preview.generations().stream()
                .map(Generation::output)
                .filter(Objects::nonNull)
                .reduce((first, second) -> second)
                .orElse(null);
        return new PreviewDetails(
                startable,
                preview.state().name(),
                preview.startedBy(),
                preview.startedAt(),
                preview.endsAt(),
                shown.version().label(),
                next,
                preview.reason(),
                output,
                addresses.of(preview.workItemId()).orElse(null));
    }
}
