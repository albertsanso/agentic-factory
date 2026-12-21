package dev.asf.knowledge.core.application.storeartifact;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.knowledge.core.ArtifactDetails;
import dev.asf.knowledge.core.ArtifactSchemas;
import dev.asf.knowledge.core.InvalidArtifactException;
import dev.asf.knowledge.core.application.InMemoryKnowledge;
import dev.asf.knowledge.core.domain.model.Artifact;
import dev.asf.knowledge.core.domain.model.ArtifactType;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StoreArtifactCommandHandlerTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 1));
    private static final String REPORT_SCHEMA = """
            {"type":"object","required":["output","defectsFound"],
             "properties":{"output":{"type":"string"},"defectsFound":{"type":"boolean"}}}""";

    private static final String PATCH_SCHEMA = """
            {"x-content-media-type":"text/x-diff","type":"object","required":["baseCommit"],
             "properties":{"baseCommit":{"type":"string","minLength":1}},"additionalProperties":false}""";

    private final InMemoryKnowledge knowledge = new InMemoryKnowledge();
    private final StoreArtifactCommandHandler handler = new StoreArtifactCommandHandler(knowledge, knowledge);

    StoreArtifactCommandHandlerTest() {
        knowledge.insertIfAbsent(new ArtifactType("report", "1.0.0", REPORT_SCHEMA, "hash"));
    }

    @Test
    void aSecondRoundStoresVersionTwoAndKeepsVersionOne() {
        store(new UUID(1, 1), "implement", "{\"output\":\"first\",\"defectsFound\":false}");
        var second = store(new UUID(1, 2), "implement", "{\"output\":\"second\",\"defectsFound\":false}");

        assertEquals(2, second.version());
        assertEquals(
                java.util.List.of(1, 2),
                knowledge.versions(WORK_ITEM, "implement", "report").stream()
                        .map(Artifact::version)
                        .toList());
    }

    @Test
    void versionsCountPerStage() {
        store(new UUID(1, 1), "implement", "{\"output\":\"a\",\"defectsFound\":false}");

        assertEquals(1, store(new UUID(1, 2), "test", "{\"output\":\"b\",\"defectsFound\":false}").version());
    }

    @Test
    void storingTheSameCommandTwiceStoresOneArtifact() {
        var content = "{\"output\":\"a\",\"defectsFound\":false}";
        var first = store(new UUID(1, 1), "implement", content);
        var again = store(new UUID(1, 1), "implement", content);

        assertEquals(first.id(), again.id());
        assertEquals(1, knowledge.artifacts.size());
        assertEquals(1, knowledge.events.size());
    }

    @Test
    void equalContentOfTwoArtifactsIsStoredOnce() {
        var content = "{\"output\":\"same\",\"defectsFound\":false}";
        store(new UUID(1, 1), "implement", content);
        store(new UUID(1, 2), "test", content);

        assertEquals(2, knowledge.artifacts.size());
        assertEquals(1, knowledge.contents.size());
        assertEquals(knowledge.artifacts.get(0).sha256(), knowledge.artifacts.get(1).sha256());
    }

    @Test
    void refusesContentThatBreaksTheSchemaAndStoresNothing() {
        var e = assertThrows(
                InvalidArtifactException.class,
                () -> store(new UUID(1, 1), "implement", "{\"output\":1}"));

        assertTrue(e.getMessage().contains("report@1.0.0"), e.getMessage());
        assertTrue(knowledge.artifacts.isEmpty());
        assertTrue(knowledge.contents.isEmpty());
    }

    @Test
    void refusesContentThatIsNotJson() {
        assertThrows(InvalidArtifactException.class, () -> store(new UUID(1, 1), "implement", "plain text"));
        assertTrue(knowledge.artifacts.isEmpty());
    }

    @Test
    void refusesAnUnpublishedTypeVersion() {
        var e = assertThrows(
                InvalidArtifactException.class,
                () -> handler.handle(command(new UUID(1, 1), "implement", "report", "9.9.9", "{}")));

        assertTrue(e.getMessage().contains("9.9.9"), e.getMessage());
    }

    @Test
    void storesTheContentOfARawTypeAsItIsAndChecksItsAttributes() {
        ArtifactSchemas.requireValid(PATCH_SCHEMA);
        knowledge.insertIfAbsent(new ArtifactType("patch", "1.0.0", PATCH_SCHEMA, "hash"));
        var content = new byte[] {'+', (byte) 0xE9, (byte) 0x85, 0, '\n'};

        var artifact = (ArtifactDetails) handler
                .handle(rawCommand(new UUID(1, 1), Map.of("baseCommit", "abc"), content))
                .getResponse();

        assertArrayEquals(content, knowledge.contents.get(artifact.sha256()));
        assertEquals(content.length, artifact.size());
    }

    @Test
    void refusesAMissingAndAnExtraAttributeOfARawType() {
        knowledge.insertIfAbsent(new ArtifactType("patch", "1.0.0", PATCH_SCHEMA, "hash"));

        for (var attributes : List.of(Map.<String, String>of(), Map.of("baseCommit", "abc", "other", "x"))) {
            assertThrows(
                    InvalidArtifactException.class,
                    () -> handler.handle(rawCommand(new UUID(1, 1), attributes, new byte[] {1})));
        }
        assertTrue(knowledge.artifacts.isEmpty());
        assertTrue(knowledge.contents.isEmpty());
    }

    private static StoreArtifactCommand rawCommand(UUID id, Map<String, String> attributes, byte[] content) {
        return new StoreArtifactCommand(
                id, WORK_ITEM, "implement", "patch", "1.0.0", null, 0, attributes, content);
    }

    private ArtifactDetails store(UUID id, String stage, String content) {
        return (ArtifactDetails) handler.handle(command(id, stage, "report", "1.0.0", content)).getResponse();
    }

    private static StoreArtifactCommand command(UUID id, String stage, String type, String version, String content) {
        return new StoreArtifactCommand(
                id,
                WORK_ITEM,
                stage,
                type,
                version,
                new RunId(UUID.randomUUID()),
                1,
                Map.of(),
                content.getBytes(StandardCharsets.UTF_8));
    }
}
