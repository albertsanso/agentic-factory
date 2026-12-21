package dev.asf.agentexecution.core;

import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import java.nio.charset.StandardCharsets;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The content of the artifacts that agent execution stores, and how to read it back. */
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

    /**
     * The change that a {@code change-set} artifact holds. From {@code 2.0.0} the content is the patch and the rest is in
     * the attributes; {@code 1.0.0}, stored by earlier releases, is JSON that holds all three.
     */
    public static RunChanges changeSet(StoredArtifact artifact) {
        var record = artifact.record();
        return switch (record.schemaVersion()) {
            case "1.0.0" -> {
                JsonNode change = JSON.readTree(new String(artifact.content(), StandardCharsets.UTF_8));
                yield new RunChanges(
                        change.get("baseCommit").asString(),
                        Patch.of(change.get("patch").asString().getBytes(StandardCharsets.UTF_8)),
                        change.get("threeWay").asBoolean());
            }
            case "2.0.0" -> new RunChanges(
                    record.attributes().get(StageReports.BASE_COMMIT),
                    Patch.of(artifact.content()),
                    Boolean.parseBoolean(record.attributes().get(StageReports.THREE_WAY)));
            default -> throw new IllegalStateException("Cannot read a change set of version " + record.schemaVersion());
        };
    }
}
