package dev.asf.changedelivery.core.domain.model;

import java.util.List;

/** The build of the commit of a repository in a release. {@code failed} names the checks that did not pass. */
public record ReleaseBuild(State state, List<String> failed) {

    public enum State {
        PASSED,
        /** No check ran: shown to those who sign, and holds nothing. */
        NONE,
        RUNNING,
        /** Failed, or cancelled. */
        BROKEN;

        public boolean holds() {
            return this == RUNNING || this == BROKEN;
        }
    }

    public ReleaseBuild {
        failed = List.copyOf(failed);
    }
}
