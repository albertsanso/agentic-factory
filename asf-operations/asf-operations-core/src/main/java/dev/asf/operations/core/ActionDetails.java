package dev.asf.operations.core;

import java.util.Set;

/** An agreed action that did not surely start, with whom of the asked users is on call. */
public record ActionDetails(
        String repository, String project, String action, String state, Set<String> tell) {

    public ActionDetails {
        tell = Set.copyOf(tell);
    }
}
