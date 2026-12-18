package dev.asf.agentworker.core;

import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.List;
import java.util.Map;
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
     * format takes none inside a field.
     */
    @SuppressWarnings("unchecked")
    Map<String, Object> asField() {
        var schema = new java.util.LinkedHashMap<>(JSON.readValue(text, Map.class));
        schema.remove("$schema");
        return schema;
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
