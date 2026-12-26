package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.ExternalTool;
import dev.asf.agentexecution.core.domain.model.ToolDefinitionContent;
import dev.asf.agentexecution.core.domain.model.ToolServerContact;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.toolgateway.api.ExternalToolName;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.albertsanso.commons.event.Event;

/** The registry of external tools in memory, with what was published. */
public class InMemoryExternalTools implements ExternalTools {

    private final Map<String, ExternalTool> tools = new LinkedHashMap<>();
    private final Map<String, ToolDefinitionContent> definitions = new LinkedHashMap<>();
    private final Map<String, ToolServerContact> contacts = new LinkedHashMap<>();
    public final List<Event> published = new ArrayList<>();
    public int reads;

    /** A look showed this tool, with one argument of the given name; answers its digest. */
    public String seen(String server, String name, String argument) {
        var definition = ToolDefinitionContent.of(
                name,
                "Does " + name,
                Map.of("type", "object", "properties", Map.of(argument, Map.of("type", "string"))),
                true);
        addDefinition(definition);
        var tool = tools.get(server + "__" + name);
        if (tool == null) {
            save(ExternalTool.firstSeen(server, name, definition.digest(), Instant.EPOCH));
        } else {
            tool.seen(definition.digest(), Instant.EPOCH);
            save(tool);
        }
        return definition.digest();
    }

    public void approve(String joined, String digest) {
        tools.get(joined).approve(digest, "ada", "Reads only", Instant.EPOCH);
    }

    public void withdraw(String joined) {
        tools.get(joined).withdraw("ada", "Leaks", Instant.EPOCH);
    }

    @Override
    public <T> T inTool(String server, String name, Supplier<T> action) {
        return action.get();
    }

    @Override
    public Optional<ExternalTool> find(String server, String name) {
        reads++;
        return Optional.ofNullable(tools.get(new ExternalToolName(server, name).joined()));
    }

    @Override
    public List<ExternalTool> all() {
        return List.copyOf(tools.values());
    }

    @Override
    public void save(ExternalTool tool) {
        tools.put(tool.joinedName(), tool);
        tool.getEvents().forEach(event -> {
            if (!published.contains(event)) {
                published.add(event);
            }
        });
    }

    @Override
    public void addDefinition(ToolDefinitionContent definition) {
        var stored = definitions.putIfAbsent(definition.digest(), definition);
        if (stored != null && !Arrays.equals(stored.content(), definition.content())) {
            throw new IllegalStateException("The definition is stored with other content");
        }
    }

    @Override
    public Optional<ToolDefinitionContent> definition(String digest) {
        return Optional.ofNullable(definitions.get(digest));
    }

    @Override
    public List<ToolServerContact> contacts() {
        return List.copyOf(contacts.values());
    }

    @Override
    public void reached(String server, Instant at) {
        contacts.put(server, new ToolServerContact(server, at, null));
    }

    @Override
    public void failed(String server, String problem) {
        var last = contacts.get(server);
        contacts.put(server, new ToolServerContact(server, last == null ? null : last.lastContact(), problem));
    }
}
