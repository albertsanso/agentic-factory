package dev.asf.agentworker.runtime;

import dev.asf.agentworker.core.domain.port.AgentPrompts;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Reads {@code <role>/prompt.md} for every role at startup. */
class PromptDirectory implements AgentPrompts {

    private final Map<String, String> prompts = new HashMap<>();

    PromptDirectory(Path directory) throws IOException {
        try (var roles = Files.newDirectoryStream(directory, Files::isDirectory)) {
            for (var role : roles) {
                prompts.put(role.getFileName().toString(), Files.readString(role.resolve("prompt.md")));
            }
        }
        if (prompts.isEmpty()) {
            throw new IllegalStateException("No agent prompts found in " + directory.toAbsolutePath());
        }
    }

    @Override
    public Optional<String> forRole(String role) {
        return Optional.ofNullable(prompts.get(role));
    }
}
