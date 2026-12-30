package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;

/** How a change of a release starts and ends: of the revision that the person read, and of no newer one. */
public final class Releases {

    private Releases() {}

    public static Release read(ReleaseRepository releases, String project, int number, int revision) {
        var release = releases.find(project, number)
                .orElseThrow(() -> new ReleaseRefusedException(
                        ReleaseRefusedException.Reason.NOT_FOUND, "There is no release " + number));
        if (release.revision() != revision) {
            throw changed();
        }
        return release;
    }

    public static void store(ReleaseRepository releases, Release release) {
        store(releases, release, () -> {});
    }

    public static void store(ReleaseRepository releases, Release release, Runnable alongside) {
        if (!releases.update(release, alongside)) {
            throw changed();
        }
    }

    private static ReleaseRefusedException changed() {
        return ReleaseRefusedException.conflict("The release changed after you had read it: read it again");
    }
}
