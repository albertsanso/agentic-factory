package dev.asf.changedelivery.core;

import java.util.List;

/**
 * The releases of a project, the newest first. {@code releasing} says that the workflow of the project has releases, so
 * that one can be prepared; earlier ones stay listed without it.
 */
public record ReleaseList(boolean releasing, List<ReleaseDetails> releases) {

    public ReleaseList {
        releases = List.copyOf(releases);
    }
}
