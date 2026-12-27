package dev.asf.preview.core.application.startpreview;

import dev.asf.preview.core.PreviewRejected;
import dev.asf.preview.core.PreviewRejected.Reason;
import dev.asf.preview.core.VersionChoice;
import dev.asf.preview.core.domain.model.Preview;
import dev.asf.preview.core.domain.port.PreviewAddresses;
import dev.asf.preview.core.domain.port.PreviewRepository;
import dev.asf.preview.core.domain.port.PreviewRules;
import dev.asf.workmanagement.api.WorkItemApi;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class StartPreviewCommandHandler extends DomainCommandHandler<StartPreviewCommand> {

    private final PreviewRepository previews;
    private final WorkItemApi workItems;
    private final PreviewRules rules;
    private final PreviewAddresses addresses;
    private final VersionChoice versions;
    private final Clock clock;
    private final Duration lifetime;
    private final int limit;

    public StartPreviewCommandHandler(PreviewRepository previews, WorkItemApi workItems, PreviewRules rules, PreviewAddresses addresses, VersionChoice versions, Clock clock, Duration lifetime, int limit) {
        this.previews = previews;
        this.workItems = workItems;
        this.rules = rules;
        this.addresses = addresses;
        this.versions = versions;
        this.clock = clock;
        this.lifetime = lifetime;
        this.limit = limit;
    }

    @Override
    public DomainCommandResponse handle(StartPreviewCommand command) {
        var id = command.workItemId();
        var workItem = workItems.find(id)
                .orElseThrow(() -> new PreviewRejected(Reason.NOT_FOUND, "There is no work item " + id));
        if (previews.findLive(id).isPresent()) {
            return DomainCommandResponse.successResponse(id);
        }
        if (rules.of(workItem.repository()).isEmpty()) {
            throw new PreviewRejected(
                    Reason.REFUSED,
                    "The repository '%s' does not say how its application starts: set asf.sandbox.repositories.%s.preview"
                            .formatted(workItem.repository(), workItem.repository()));
        }
        if (addresses.of(id).isEmpty()) {
            throw new PreviewRejected(Reason.REFUSED, "Previews have no address: set ASF_PREVIEW_URL");
        }
        var version = switch (versions.choose(workItem)) {
            case VersionChoice.Show show -> show.version();
            case VersionChoice.Keep keep -> throw new PreviewRejected(Reason.REFUSED, keep.refusal());
            case VersionChoice.End end -> throw new PreviewRejected(Reason.REFUSED, end.reason());
        };
        var preview = Preview.start(
                UUID.randomUUID(), id, workItem.repository(), command.user(), version, clock.instant(), lifetime);
        if (previews.insert(preview, limit) == PreviewRepository.Outcome.LIMIT) {
            throw new PreviewRejected(
                    Reason.LIMIT,
                    "There are %d previews already, which is the limit: one must be stopped first".formatted(limit));
        }
        return DomainCommandResponse.successResponse(id);
    }
}
