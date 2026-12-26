package dev.asf.toolgateway.api;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The external servers of an installation, by name. The control plane and the tool gateway read the same file, and
 * both check all of it here, so that neither starts with what the other would refuse.
 */
public record ToolServers(Map<String, ToolServer> byName) {

    public static final ToolServers NONE = new ToolServers(Map.of());

    private static final String PREFIX = "asf.tool-servers";
    private static final Set<String> KEYS = Set.of("url", "credential", "repositories", "tools", "timeout-seconds");
    private static final Pattern HEADER = Pattern.compile("header:[A-Za-z0-9!#$%&'*+.^_`|~-]+");
    private static final Pattern LOOPBACK = Pattern.compile("localhost|127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|\\[::1\\]");

    public ToolServers {
        byName = Collections.unmodifiableMap(new TreeMap<>(byName));
    }

    public Optional<ToolServer> server(String name) {
        return Optional.ofNullable(byName.get(name));
    }

    /** The server of a configured tool, by the joined name of the tool. */
    public Optional<ToolServer> serverOf(String joined) {
        if (!ExternalToolName.isExternal(joined)) {
            return Optional.empty();
        }
        var at = joined.indexOf("__");
        return server(joined.substring(0, at)).filter(found -> found.tools().contains(joined.substring(at + 2)));
    }

    /** The joined names of all configured tools. */
    public Set<String> toolNames() {
        return byName.values().stream()
                .flatMap(server -> server.tools().stream()
                        .map(tool -> new ExternalToolName(server.name(), tool).joined()))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * Reads the parsed content of the file, {@code asf: tool-servers: ...}; null or an empty map is none.
     *
     * @throws IllegalArgumentException with what is wrong and where
     */
    public static ToolServers parse(Object content) {
        if (content == null) {
            return NONE;
        }
        var asf = only(content, "the file", "asf").get("asf");
        if (asf == null) {
            return NONE;
        }
        var servers = only(asf, "asf", "tool-servers").get("tool-servers");
        if (servers == null) {
            return NONE;
        }
        var parsed = new TreeMap<String, ToolServer>();
        map(servers, PREFIX).forEach((name, settings) ->
                parsed.put(String.valueOf(name), server(String.valueOf(name), settings)));
        return new ToolServers(parsed);
    }

    private static ToolServer server(String name, Object value) {
        var setting = PREFIX + "." + name;
        if (!ExternalToolName.isServer(name)) {
            throw new IllegalArgumentException("Server '" + name + "': the name of a server has at most 20 characters"
                    + " of a-z, 0-9 and '-'");
        }
        var settings = map(value, setting);
        settings.keySet().forEach(key -> {
            if (!KEYS.contains(String.valueOf(key))) {
                throw invalid(name, "unknown key '" + key + "'");
            }
        });
        var credential = credential(name, settings.get("credential"));
        return new ToolServer(
                name,
                url(name, settings.get("url"), credential != null),
                credential,
                repositories(name, settings.get("repositories")),
                tools(name, settings.get("tools")),
                timeout(name, settings.get("timeout-seconds")));
    }

    private static String credential(String server, Object value) {
        if (value == null || "none".equals(value)) {
            return null;
        }
        if (value instanceof String text && (text.equals("bearer") || HEADER.matcher(text).matches())) {
            return text;
        }
        throw invalid(server, "credential must be bearer, header:<name> or none");
    }

    private static URI url(String server, Object value, boolean withCredential) {
        URI url;
        try {
            url = value instanceof String text ? URI.create(text) : null;
        } catch (IllegalArgumentException e) {
            url = null;
        }
        if (url == null || url.getHost() == null || url.getUserInfo() != null
                || !("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))) {
            throw invalid(server, "url must be an http or https address, without a user");
        }
        if (withCredential && "http".equalsIgnoreCase(url.getScheme()) && !LOOPBACK.matcher(url.getHost()).matches()) {
            throw invalid(server, "a credential is sent over https only, or to the same machine");
        }
        return url;
    }

    private static Set<String> repositories(String server, Object value) {
        if ("all".equals(value)) {
            return null;
        }
        if (value instanceof List<?> list && !list.isEmpty() && list.stream().allMatch(String.class::isInstance)) {
            return list.stream().map(String.class::cast).collect(Collectors.toCollection(LinkedHashSet::new));
        }
        throw invalid(server, "repositories must be a list of repositories, or 'all'; there is no default");
    }

    private static List<String> tools(String server, Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            throw invalid(server, "tools must be a list of the names of tools");
        }
        var tools = new ArrayList<String>();
        for (var entry : list) {
            if (!(entry instanceof String tool)) {
                throw invalid(server, "tools must be a list of the names of tools");
            }
            try {
                new ExternalToolName(server, tool);
            } catch (IllegalArgumentException e) {
                throw invalid(server, e.getMessage());
            }
            if (!tools.contains(tool)) {
                tools.add(tool);
            }
        }
        return tools;
    }

    private static Duration timeout(String server, Object value) {
        if (value == null) {
            return Duration.ofSeconds(60);
        }
        if (value instanceof Integer seconds && seconds >= 1 && seconds <= 300) {
            return Duration.ofSeconds(seconds);
        }
        throw invalid(server, "timeout-seconds must be a number from 1 to 300");
    }

    private static Map<?, ?> only(Object value, String where, String key) {
        var map = map(value, where);
        map.keySet().forEach(found -> {
            if (!key.equals(found)) {
                throw new IllegalArgumentException("Unknown key '" + found + "' in " + where);
            }
        });
        return map;
    }

    private static Map<?, ?> map(Object value, String where) {
        if (value instanceof Map<?, ?> map) {
            return map;
        }
        throw new IllegalArgumentException(where + " must be a map");
    }

    private static IllegalArgumentException invalid(String server, String problem) {
        return new IllegalArgumentException("Server '" + server + "': " + problem);
    }
}
