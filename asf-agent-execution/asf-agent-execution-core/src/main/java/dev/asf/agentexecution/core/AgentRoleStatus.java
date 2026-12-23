package dev.asf.agentexecution.core;

import java.util.List;

/**
 * The versions of a role: the released one, which new work gets, and every published one, lowest first.
 * {@code released} is null for a role that has no release.
 */
public record AgentRoleStatus(String role, String released, List<Version> versions) {

    /** {@code evaluated} says whether it passed an evaluation when released, or has a complete one now. */
    public record Version(String version, boolean evaluated) {}
}
