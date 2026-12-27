package dev.asf.preview.core;

import dev.asf.platform.kernel.RunId;

/**
 * Where a request to the address of a preview goes. {@code DENIED} covers everything that reveals nothing: no visit, an
 * ended session, no access. For {@code RUNNING}, {@code sandbox} and {@code attempt} name what answers, and
 * {@code firstSight} says that the visit has not seen this version yet.
 */
public record Route(State state, RunId sandbox, int attempt, boolean firstSight) {

    public enum State {
        DENIED,
        STARTING,
        FAILED,
        ENDED,
        RUNNING
    }

    public static Route of(State state) {
        return new Route(state, null, 0, false);
    }
}
