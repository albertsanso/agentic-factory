package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.ExternalTool;
import dev.asf.agentexecution.core.domain.model.ToolDefinitionContent;
import dev.asf.agentexecution.core.domain.model.ToolServerContact;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** The external tools that were seen, their definitions, and how their servers answered. */
public interface ExternalTools {

    /**
     * Runs the action in a transaction in which no other one changes this tool, whether or not it is stored yet.
     */
    <T> T inTool(String server, String name, Supplier<T> action);

    Optional<ExternalTool> find(String server, String name);

    List<ExternalTool> all();

    /** Stores the tool and publishes what it recorded. */
    void save(ExternalTool tool);

    /**
     * Definitions are only added. Adding one again changes nothing; one whose digest is stored with other content is
     * refused.
     *
     * @throws IllegalStateException if the digest has other content
     */
    void addDefinition(ToolDefinitionContent definition);

    Optional<ToolDefinitionContent> definition(String digest);

    List<ToolServerContact> contacts();

    /** The server listed its tools. */
    void reached(String server, Instant at);

    /** The server could not be listed; when it last was stays. */
    void failed(String server, String problem);
}
