package dev.asf.agentexecution.core;

import java.util.List;

/**
 * The versions of a role: the released one, which new work gets, and every published one, lowest first.
 * {@code released} is null for a role that has no release. {@code canary} is the version that a running canary gives to
 * some of the new work, or null; for which repositories is not said here, as those outside their projects read this too.
 */
public record AgentRoleStatus(String role, String released, String canary, List<Version> versions) {

    /**
     * {@code evaluated} says whether it passed an evaluation when released, or has a complete one now. With an
     * {@code approval} of {@code WAITING} or {@code DECLINED} no work can get it.
     */
    public record Version(String version, boolean evaluated, String approval) {}
}
