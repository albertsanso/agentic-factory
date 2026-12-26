package dev.asf.toolgateway.api;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The name of a tool of an external server, {@code <server>__<tool>}: the only place that knows how the two are
 * joined. A server name has no underscore, so the parts are never in doubt, and no built-in tool has two in a
 * row.
 */
public record ExternalToolName(String server, String tool) {

    private static final String SEPARATOR = "__";

    private static final Pattern SERVER = Pattern.compile("[a-z0-9-]{1,20}");

    /** What a model accepts as the name of a tool. */
    private static final Pattern WHOLE = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    public ExternalToolName {
        Objects.requireNonNull(server, "server must not be null");
        Objects.requireNonNull(tool, "tool must not be null");
        if (!isServer(server)) {
            throw new IllegalArgumentException(
                    "The name of a server has at most 20 characters of a-z, 0-9 and '-': " + server);
        }
        if (tool.isEmpty() || !WHOLE.matcher(server + SEPARATOR + tool).matches()) {
            throw new IllegalArgumentException(("The name %s__%s must have at most 64 characters of A-Z, a-z, 0-9,"
                    + " '_' and '-'").formatted(server, tool));
        }
    }

    public static boolean isServer(String name) {
        return name != null && SERVER.matcher(name).matches();
    }

    /**
     * Whether the name is meant as that of an external tool, whether or not such a tool is configured. It errs on
     * the side of true, as what is sent to such a tool leaves the factory.
     */
    public static boolean isExternal(String name) {
        return name != null && name.contains(SEPARATOR);
    }

    /** @throws IllegalArgumentException if the name is not that of an external tool */
    public static ExternalToolName parse(String name) {
        int at = name.indexOf(SEPARATOR);
        if (at < 0) {
            throw new IllegalArgumentException("Not the name of an external tool: " + name);
        }
        return new ExternalToolName(name.substring(0, at), name.substring(at + SEPARATOR.length()));
    }

    /** The joined name, as definitions, models, records and the API know the tool. */
    public String joined() {
        return server + SEPARATOR + tool;
    }
}
