package dev.asf.llmgateway.adapter.anthropic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The report schemas are sent to the model as they are, so they use only what its output format supports. */
class ShippedReportSchemaTest {

    private static final Set<String> SUPPORTED =
            Set.of("$schema", "title", "description", "type", "properties", "required", "additionalProperties", "items",
                    "enum");

    @Test
    void usesOnlyWhatTheOutputFormatSupports() throws IOException {
        for (var version : List.of("1.0.0", "2.0.0", "3.0.0")) {
            var text = Files.readString(Path.of("../../config/artifact-types/report", version + ".json"));
            check(new ObjectMapper().readValue(text, Map.class));
        }
    }

    private static void check(Map<?, ?> schema) {
        schema.keySet().forEach(key -> assertFalse(!SUPPORTED.contains(key), "Unsupported: " + key));
        if ("object".equals(schema.get("type"))) {
            var properties = (Map<?, ?>) schema.get("properties");
            assertEquals(false, schema.get("additionalProperties"));
            assertEquals(Set.copyOf((List<?>) schema.get("required")), properties.keySet());
            properties.values().forEach(property -> check((Map<?, ?>) property));
        }
        if (schema.get("items") instanceof Map<?, ?> items) {
            check(items);
        }
    }
}
