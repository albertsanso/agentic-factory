package dev.asf.toolgateway.runtime;

import dev.asf.toolgateway.core.domain.model.ToolPolicy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.Yaml;

/** Reads {@code <role>/tools.yaml} for every role. A role without the file gets no tools. */
final class ToolPolicyFiles {

    private ToolPolicyFiles() {}

    static ToolPolicy read(Path directory) throws IOException {
        var toolsByRole = new HashMap<String, Set<String>>();
        try (var roles = Files.newDirectoryStream(directory, Files::isDirectory)) {
            for (var role : roles) {
                var file = role.resolve("tools.yaml");
                if (Files.exists(file)) {
                    toolsByRole.put(role.getFileName().toString(), tools(file));
                }
            }
        }
        return new ToolPolicy(toolsByRole);
    }

    private static Set<String> tools(Path file) throws IOException {
        Map<String, List<String>> content = new Yaml().load(Files.readString(file));
        return Set.copyOf(content.get("tools"));
    }
}
