package dev.asf.knowledge.core;

import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/** Checks JSON against a JSON Schema (draft 2020-12). Stateless. */
public final class ArtifactSchemas {

    /** A type whose schema holds this keyword has content that is not JSON, such as {@code text/x-diff}. */
    private static final String CONTENT_MEDIA_TYPE = "x-content-media-type";

    private static final JsonMapper JSON = new JsonMapper();

    private ArtifactSchemas() {}

    /** True if the content of the type is stored as it is, and the schema describes the attributes. */
    public static boolean describesAttributes(String schema) {
        return JSON.readTree(schema).has(CONTENT_MEDIA_TYPE);
    }

    /** The errors of {@code attributes}, as a JSON object of strings, against {@code schema}. */
    public static List<String> attributeErrors(String schema, Map<String, String> attributes) {
        return errors(schema, JSON.writeValueAsBytes(attributes));
    }

    /** Throws if {@code schema} is not a JSON Schema. */
    public static void requireValid(String schema) {
        List<com.networknt.schema.Error> errors;
        try {
            errors = registry()
                    .getSchema(SchemaLocation.of("https://json-schema.org/draft/2020-12/schema"))
                    .validate(schema, InputFormat.JSON);
            registry().getSchema(schema, InputFormat.JSON);
        } catch (RuntimeException e) {
            throw new InvalidArtifactTypeException("not a JSON Schema: " + e.getMessage(), e);
        }
        if (!errors.isEmpty()) {
            throw new InvalidArtifactTypeException("not a JSON Schema: "
                    + errors.stream().map(error -> error.getInstanceLocation() + ": " + error.getMessage()).collect(Collectors.joining("; ")));
        }
    }

    /** The errors of {@code content} against {@code schema}, empty if it follows it. */
    public static List<String> errors(String schema, byte[] content) {
        var text = new String(content, StandardCharsets.UTF_8);
        try {
            return registry().getSchema(schema, InputFormat.JSON).validate(text, InputFormat.JSON).stream()
                    .map(error -> error.getInstanceLocation() + ": " + error.getMessage())
                    .collect(Collectors.toList());
        } catch (RuntimeException e) {
            return List.of("not valid JSON: " + e.getMessage());
        }
    }

    private static SchemaRegistry registry() {
        return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
    }
}
