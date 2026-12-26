package dev.asf.platform.kernel;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What identifies the definition of a tool of an external server: SHA-256 over the canonical JSON of what agents get
 * of it and what its approval rests on. The tool gateway and the control plane must compute it alike.
 */
public final class ToolDigest {

    private ToolDigest() {}

    /** The canonical JSON. {@code description} may be null, as none; {@code readOnlyHint} is null if not said. */
    public static String content(
            String name, String description, Map<String, Object> inputSchema, Boolean readOnlyHint) {
        var definition = new LinkedHashMap<String, Object>();
        definition.put("name", name);
        definition.put("description", description == null ? "" : description);
        definition.put("inputSchema", inputSchema);
        definition.put("readOnlyHint", readOnlyHint);
        return CanonicalJson.write(definition);
    }

    public static String of(String name, String description, Map<String, Object> inputSchema, Boolean readOnlyHint) {
        return sha256(content(name, description, inputSchema, readOnlyHint));
    }

    private static String sha256(String content) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
