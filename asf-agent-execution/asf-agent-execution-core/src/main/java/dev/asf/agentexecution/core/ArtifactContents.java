package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.RunChanges;
import java.nio.charset.StandardCharsets;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The JSON of the artifacts that agent execution stores, and how to read it back. */
public final class ArtifactContents {

    private static final JsonMapper JSON = new JsonMapper();

    private ArtifactContents() {}

    /** The report of a worker that sent only its text. */
    public static String report(String output, boolean defectsFound) {
        return JSON.createObjectNode()
                .put("output", output == null ? "" : output)
                .put("defectsFound", defectsFound)
                .toString();
    }

    /** The text of a report: its {@code output} if it has one, else all of it. */
    public static String reportText(byte[] content) {
        var report = JSON.readTree(new String(content, StandardCharsets.UTF_8));
        var output = report.get("output");
        return output != null && output.isString() ? output.asString() : report.toString();
    }

    public static byte[] changeSet(RunChanges changes) {
        return JSON.createObjectNode()
                .put("baseCommit", changes.baseCommit())
                .put("patch", changes.patch())
                .put("threeWay", changes.threeWay())
                .toString()
                .getBytes(StandardCharsets.UTF_8);
    }

    public static RunChanges changeSet(byte[] content) {
        JsonNode change = JSON.readTree(new String(content, StandardCharsets.UTF_8));
        return new RunChanges(
                change.get("baseCommit").asString(), change.get("patch").asString(), change.get("threeWay").asBoolean());
    }
}
