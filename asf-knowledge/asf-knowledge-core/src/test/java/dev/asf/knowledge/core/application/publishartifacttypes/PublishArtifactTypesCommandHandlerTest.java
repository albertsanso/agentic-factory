package dev.asf.knowledge.core.application.publishartifacttypes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.knowledge.core.DeclaredArtifactType;
import dev.asf.knowledge.core.InvalidArtifactTypeException;
import dev.asf.knowledge.core.application.InMemoryKnowledge;
import java.util.List;
import org.junit.jupiter.api.Test;

class PublishArtifactTypesCommandHandlerTest {

    private final InMemoryKnowledge knowledge = new InMemoryKnowledge();
    private final PublishArtifactTypesCommandHandler handler = new PublishArtifactTypesCommandHandler(knowledge);

    @Test
    void publishesEachDeclaredVersionOnce() {
        var declared = List.of(new DeclaredArtifactType("a.json", "report", "1.0.0", "{\"type\":\"object\"}"));

        handler.handle(new PublishArtifactTypesCommand(declared));
        handler.handle(new PublishArtifactTypesCommand(declared));

        assertEquals(1, knowledge.types.size());
    }

    @Test
    void refusesASchemaThatIsNotOneNamingItsFileAndPublishesNothing() {
        var e = assertThrows(
                InvalidArtifactTypeException.class,
                () -> handler.handle(new PublishArtifactTypesCommand(List.of(
                        new DeclaredArtifactType("a.json", "report", "1.0.0", "{}"),
                        new DeclaredArtifactType("bad/1.0.0.json", "bad", "1.0.0", "{\"type\": 5}")))));

        assertTrue(e.getMessage().startsWith("bad/1.0.0.json:"), e.getMessage());
        assertTrue(knowledge.types.isEmpty());
    }

    @Test
    void refusesAPublishedVersionWithOtherContent() {
        handler.handle(new PublishArtifactTypesCommand(
                List.of(new DeclaredArtifactType("a.json", "report", "1.0.0", "{\"type\":\"object\"}"))));

        var e = assertThrows(
                InvalidArtifactTypeException.class,
                () -> handler.handle(new PublishArtifactTypesCommand(
                        List.of(new DeclaredArtifactType("a.json", "report", "1.0.0", "{\"type\":\"string\"}")))));

        assertTrue(e.getMessage().contains("report@1.0.0 is published with other content"), e.getMessage());
    }
}
