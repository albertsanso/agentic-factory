package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;

/** Who can decide about a release now. */
public final class ReleaseDeciders {

    private ReleaseDeciders() {}

    /** The roles as which this person could sign it; none for a release that does not wait. */
    public static List<String> roles(Release release, String user, Projects projects) {
        if (release.state() != ReleaseState.IN_SIGN_OFF) {
            return List.of();
        }
        var submission = release.submission().orElseThrow();
        if (submission.decidedBy(user)
                || release.statements().stream().anyMatch(statement -> statement.author().equals(user))
                || !projects.accessOf(user).allows(release.project())) {
            return List.of();
        }
        var held = projects.approverRolesOf(user, release.project());
        return submission.missingRoles().stream().filter(held::contains).toList();
    }
}
