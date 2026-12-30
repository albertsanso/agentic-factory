package dev.asf.changedelivery.core.application.tagrelease;

import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.ReleaseTags;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * One repository at a time, each stored before the next, so that a repeat goes on where it stopped. What the platform
 * refuses is kept with the repository; anything else throws, so that the command is sent again.
 */
public class TagReleaseCommandHandler extends DomainCommandHandler<TagReleaseCommand> {

    private final ReleaseRepository releases;
    private final ReleaseTags tags;

    public TagReleaseCommandHandler(ReleaseRepository releases, ReleaseTags tags) {
        this.releases = releases;
        this.tags = tags;
    }

    @Override
    public DomainCommandResponse handle(TagReleaseCommand command) {
        var repositories = find(command).untagged().stream().map(ReleaseRange::repository).toList();
        for (var repository : repositories) {
            var release = find(command);
            var range = release.untagged().stream()
                    .filter(one -> one.repository().equals(repository))
                    .findFirst()
                    .orElse(null);
            if (range == null) {
                continue;
            }
            if (tag(release, range) && !releases.commit(release)) {
                throw new IllegalStateException("The release changed while it was tagged");
            }
        }
        return DomainCommandResponse.successResponse(command.number());
    }

    /** Whether the release changed. */
    private boolean tag(Release release, ReleaseRange range) {
        try {
            var name = tags.name(range.repository(), release.version());
            var message = "Release %s of project %s\n\nDigest %s\n".formatted(
                    release.version(), release.project(), release.submission().orElseThrow().digest());
            var elsewhere = tags.create(range, name, message);
            return elsewhere.isPresent()
                    ? release.tagFailed(range.repository(), ReleaseTags.exists(name, elsewhere.get()))
                    : release.tagged(range.repository(), name);
        } catch (DeliveryRefused e) {
            return release.tagFailed(range.repository(), e.getMessage());
        }
    }

    private Release find(TagReleaseCommand command) {
        return releases.find(command.project(), command.number())
                .orElseThrow(() -> new ReleaseRefusedException(
                        ReleaseRefusedException.Reason.NOT_FOUND, "There is no release " + command.number()));
    }
}
