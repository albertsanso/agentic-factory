package dev.asf.preview.core.application.stoppreview;

import dev.asf.preview.core.domain.port.PreviewRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class StopPreviewCommandHandler extends DomainCommandHandler<StopPreviewCommand> {

    private final PreviewRepository previews;

    public StopPreviewCommandHandler(PreviewRepository previews) {
        this.previews = previews;
    }

    @Override
    public DomainCommandResponse handle(StopPreviewCommand command) {
        previews.findLive(command.workItemId()).ifPresent(live ->
                previews.update(live.id(), preview -> preview.end(command.reason(), command.user())));
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
