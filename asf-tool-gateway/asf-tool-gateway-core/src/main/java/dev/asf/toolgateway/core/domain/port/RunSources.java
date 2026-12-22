package dev.asf.toolgateway.core.domain.port;

import dev.asf.agentexecution.api.RunGrant;

/**
 * The repository of a run as its sandbox holds it, without the changes of the work item. Opening it starts the
 * sandbox if the run has none. It and everything on what it returns throw {@code ContextUnreadableException} if
 * the repository cannot be read although the sandbox service works; any other exception means that the sandbox
 * is lost or out of reach.
 */
public interface RunSources {

    RunSource open(RunGrant grant);
}
