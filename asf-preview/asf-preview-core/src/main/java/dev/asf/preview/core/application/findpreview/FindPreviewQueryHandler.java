package dev.asf.preview.core.application.findpreview;

import dev.asf.preview.core.PreviewDetails;
import dev.asf.preview.core.domain.model.Generation;
import dev.asf.preview.core.domain.port.PreviewAddresses;
import dev.asf.preview.core.domain.port.PreviewRepository;
import java.util.Objects;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPreviewQueryHandler extends DomainQueryHandler<FindPreviewQuery, PreviewDetails> {

    private final PreviewRepository previews;
    private final PreviewAddresses addresses;

    public FindPreviewQueryHandler(PreviewRepository previews, PreviewAddresses addresses) {
        this.previews = previews;
        this.addresses = addresses;
    }

    @Override
    public DomainQueryResponse<PreviewDetails> handle(FindPreviewQuery query) {
        return previews.findLatest(query.workItemId())
                .map(preview -> {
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
                    return DomainQueryResponse.sucessResponse(new PreviewDetails(
                            preview.state().name(),
                            preview.startedBy(),
                            preview.startedAt(),
                            preview.endsAt(),
                            shown.version().label(),
                            next,
                            preview.reason(),
                            output,
                            addresses.of(preview.workItemId()).orElse(null)));
                })
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
