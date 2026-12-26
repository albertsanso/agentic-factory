package dev.asf.agentexecution.api;

import java.util.Optional;

/** Used by the tool gateway: it reports what external servers show, and reads what was approved. */
public interface ExternalToolRegistry {

    /** Reporting the same again changes nothing. Throws if it cannot be recorded or is refused. */
    void observe(ToolServerObservation observation);

    /** A digest never changes its meaning, so the answer may be kept. */
    Optional<ExternalToolDefinition> definition(String digest);
}
