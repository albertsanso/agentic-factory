package dev.asf.knowledge.core;

import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/** Checks JSON against a JSON Schema (draft 2020-12). Stateless. */
public final class ArtifactSchemas {

    private ArtifactSchemas() {}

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
