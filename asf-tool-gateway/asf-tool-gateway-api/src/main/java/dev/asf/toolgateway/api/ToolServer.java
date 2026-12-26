package dev.asf.toolgateway.api;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * An external MCP server as {@code config/tool-servers.yaml} describes it. {@code credential} is how the credential is
 * sent, {@code bearer} or {@code header:<name>}, or null for none; {@code repositories} are those whose runs may use it,
 * or null for all; {@code tools} are the names that the server has for those that are offered at all.
 */
public record ToolServer(
        String name, URI url, String credential, Set<String> repositories, List<String> tools, Duration timeout) {

    public ToolServer {
        repositories = repositories == null ? null : Set.copyOf(repositories);
        tools = List.copyOf(tools);
    }

    public boolean allows(String repository) {
        return repository != null && (repositories == null || repositories.contains(repository));
    }
}
