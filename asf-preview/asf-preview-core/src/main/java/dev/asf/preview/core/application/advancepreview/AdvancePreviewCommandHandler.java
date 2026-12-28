package dev.asf.preview.core.application.advancepreview;

import dev.asf.preview.core.PreviewAdvance;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AdvancePreviewCommandHandler extends DomainCommandHandler<AdvancePreviewCommand> {

    private final PreviewAdvance advance;

    public AdvancePreviewCommandHandler(PreviewAdvance advance) {
        this.advance = advance;
    }

    @Override
    public DomainCommandResponse handle(AdvancePreviewCommand command) {
        advance.advance(command.previewId());
        return DomainCommandResponse.successResponse(command.previewId());
    }
}
