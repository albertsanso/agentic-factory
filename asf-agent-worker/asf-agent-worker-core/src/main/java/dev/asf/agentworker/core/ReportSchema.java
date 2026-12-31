package dev.asf.agentworker.core;

import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.json.JsonMapper;

/**
 * The JSON Schema of the report that a run must produce. The control plane checks the report again when the run
 * finishes: this check only gives the model the chance to repair it.
 */
final class ReportSchema {

    private static final JsonMapper JSON = new JsonMapper();

    private final String text;

    ReportSchema(String text) {
        this.text = text;
    }

    /**
     * The schema as the shape of a field of the answer. Its dialect declaration is dropped: the model's output
     * format takes none inside a field. So are the bounds that the output format refuses a request for; they are
     * still checked by {@link #errors}.
     */
    @SuppressWarnings("unchecked")
    Map<String, Object> asField() {
        var schema = accepted(JSON.readValue(text, Map.class));
        schema.remove("$schema");
        return schema;
    }

    /** Claude's structured outputs take no bounds of numbers, and of arrays only {@code minItems} 0 or 1. */
    private static final Set<String> REFUSED =
            Set.of("maxItems", "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "multipleOf");

    /** A copy without what is refused. The names of properties are not keywords, and stay. */
    private static Map<String, Object> accepted(Map<?, ?> schema) {
        var copy = new LinkedHashMap<String, Object>();
        schema.forEach((key, value) -> {
            var keyword = (String) key;
            if (REFUSED.contains(keyword)
                    || keyword.equals("minItems") && value instanceof Number least && least.intValue() > 1) {
                return;
            }
            copy.put(keyword, switch (keyword) {
                case "properties", "$defs", "definitions" -> named((Map<?, ?>) value);
                case "items", "additionalProperties" -> value instanceof Map<?, ?> one ? accepted(one) : value;
                case "anyOf", "allOf" -> ((List<?>) value).stream().map(one -> accepted((Map<?, ?>) one)).toList();
                default -> value;
            });
        });
        return copy;
    }

    private static Map<String, Object> named(Map<?, ?> schemas) {
        var copy = new LinkedHashMap<String, Object>();
        schemas.forEach((name, one) -> copy.put((String) name, accepted((Map<?, ?>) one)));
        return copy;
    }

    /** What {@code report} gets wrong, empty if it follows the schema. */
    List<String> errors(String report) {
        return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(text, InputFormat.JSON)
                .validate(report, InputFormat.JSON)
                .stream()
                .map(error -> error.getInstanceLocation() + ": " + error.getMessage())
                .toList();
    }
}
