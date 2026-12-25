package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.AgentDefinitionCheck.Problem;
import java.util.List;

/** Why a request about publishing or approving a version was refused. */
public sealed interface VersionRejection {

    /** The request itself is wrong. There is at least one problem. */
    record Invalid(List<Problem> problems) implements VersionRejection {}

    /** It cannot be done as things are. */
    record Refused(String reason) implements VersionRejection {}

    record NotFound() implements VersionRejection {}
}
