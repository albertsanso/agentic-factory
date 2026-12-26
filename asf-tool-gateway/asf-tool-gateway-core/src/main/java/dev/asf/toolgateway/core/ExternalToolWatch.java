package dev.asf.toolgateway.core;

import dev.asf.agentexecution.api.ExternalToolDefinition;
import dev.asf.agentexecution.api.ExternalToolRegistry;
import dev.asf.agentexecution.api.ToolServerObservation;
import dev.asf.toolgateway.core.domain.model.ExternalDefinition;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import dev.asf.toolgateway.core.domain.port.ExternalServers;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Looks at the external servers and reports what they show to the control plane, which decides. It keeps only what
 * the last successful look showed, and the approved definitions, which never change.
 */
public class ExternalToolWatch {

    private static final Logger log = LoggerFactory.getLogger(ExternalToolWatch.class);

    /** The digest of each configured tool that the server listed. */
    private record Look(Instant at, Map<String, String> digests) {}

    private final Map<String, Set<String>> configured;
    private final ExternalServers servers;
    private final ExternalToolRegistry registry;
    private final Duration freshFor;
    private final Clock clock;
    private final Map<String, Look> looks = new ConcurrentHashMap<>();
    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final Map<String, ToolDefinition> definitions = new ConcurrentHashMap<>();

    /** {@code configured} names the tools of each server; {@code freshFor} is how long a look counts before a call. */
    public ExternalToolWatch(
            Map<String, Set<String>> configured,
            ExternalServers servers,
            ExternalToolRegistry registry,
            Duration freshFor,
            Clock clock) {
        this.configured = Map.copyOf(configured);
        this.servers = servers;
        this.registry = registry;
        this.freshFor = freshFor;
        this.clock = clock;
    }

    public Set<String> servers() {
        return configured.keySet();
    }

    /** Looks at one server now and reports what it showed, or why it could not be listed. Never throws. */
    public void observe(String server) {
        synchronized (lock(server)) {
            look(server);
        }
    }

    /**
     * The digest that the server gives for the tool, from a look that is recent enough; empty if it does not list it.
     */
    public Optional<String> digestNow(String server, String tool) throws ExternalServerException {
        if (!configured.containsKey(server)) {
            throw new ExternalServerException("The server '%s' is not configured".formatted(server));
        }
        synchronized (lock(server)) {
            var last = looks.get(server);
            if (last == null || Duration.between(last.at(), clock.instant()).compareTo(freshFor) >= 0) {
                var problem = look(server);
                if (problem.isPresent()) {
                    throw new ExternalServerException(problem.get());
                }
                last = looks.get(server);
            }
            return Optional.ofNullable(last.digests().get(tool));
        }
    }

    /** The approved definition with this digest, named as the agent knows the tool. */
    public Optional<ToolDefinition> definition(String name, String digest) {
        var key = name + " " + digest;
        var known = definitions.get(key);
        if (known != null) {
            return Optional.of(known);
        }
        var found = registry.definition(digest)
                .map(definition -> new ToolDefinition(name, definition.description(), definition.inputSchema()));
        found.ifPresent(definition -> definitions.put(key, definition));
        return found;
    }

    private Object lock(String server) {
        return locks.computeIfAbsent(server, _ -> new Object());
    }

    /** Empty if the look worked, else what was wrong. */
    private Optional<String> look(String server) {
        var tools = configured.get(server);
        // From before the request: what the server showed is at least this old.
        var started = clock.instant();
        try {
            var listed = servers.list(server).stream()
                    .filter(definition -> tools.contains(definition.name()))
                    .toList();
            looks.put(server, new Look(
                    started,
                    listed.stream().collect(Collectors.toMap(
                            ExternalDefinition::name, ExternalDefinition::digest, (first, _) -> first))));
            report(ToolServerObservation.of(
                    server,
                    listed.stream()
                            .map(definition -> new ExternalToolDefinition(
                                    definition.name(), definition.description(), definition.inputSchema(),
                                    definition.readOnlyHint()))
                            .toList()));
            return Optional.empty();
        } catch (ExternalServerException e) {
            report(ToolServerObservation.failed(server, e.getMessage()));
            return Optional.of(e.getMessage());
        }
    }

    /** A report that is not taken is not tried again here: the next look reports the same. */
    private void report(ToolServerObservation observation) {
        try {
            registry.observe(observation);
        } catch (RuntimeException e) {
            log.warn("Could not report the tools of the server {}: {}", observation.server(), e.toString());
        }
    }
}
