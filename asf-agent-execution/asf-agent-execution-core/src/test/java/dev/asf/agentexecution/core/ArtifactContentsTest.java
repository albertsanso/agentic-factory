package dev.asf.agentexecution.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ArtifactContentsTest {

    @Test
    void readsAChangeSetOfAnEarlierReleaseFromItsJson() {
        var json = "{\"baseCommit\":\"abc\",\"patch\":\"+caf\\u00e9\\n\",\"threeWay\":true}";

        var changes = ArtifactContents.changeSet(
                artifact("1.0.0", Map.of(), json.getBytes(StandardCharsets.UTF_8)));

        assertEquals(new RunChanges("abc", Patch.of("+caf\u00e9\n".getBytes(StandardCharsets.UTF_8)), true), changes);
    }

    @Test
    void readsAChangeSetAsTheRawPatchWithItsFactsInTheAttributes() {
        var bytes = new byte[] {'+', (byte) 0xE9, '\n'};

        var changes = ArtifactContents.changeSet(
                artifact("2.0.0", Map.of("baseCommit", "abc", "threeWay", "false"), bytes));

        assertEquals(new RunChanges("abc", Patch.of(bytes), false), changes);
    }

    @Test
    void refusesAChangeSetOfAVersionThatItDoesNotKnow() {
        var artifact = artifact("3.0.0", Map.of("baseCommit", "abc", "threeWay", "false"), new byte[0]);

        assertThrows(IllegalStateException.class, () -> ArtifactContents.changeSet(artifact));
    }

    private static StoredArtifact artifact(String schemaVersion, Map<String, String> attributes, byte[] content) {
        return new StoredArtifact(
                new ArtifactRecord(
                        UUID.randomUUID(),
                        new WorkItemId(UUID.randomUUID()),
                        "implement",
                        "change-set",
                        1,
                        null,
                        0,
                        schemaVersion,
                        "0".repeat(64),
                        content.length,
                        attributes,
                        Instant.EPOCH),
                content);
    }
}
