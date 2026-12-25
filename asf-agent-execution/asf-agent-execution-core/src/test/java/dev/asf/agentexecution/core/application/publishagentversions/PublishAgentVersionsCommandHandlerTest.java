package dev.asf.agentexecution.core.application.publishagentversions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.agentexecution.core.DeclaredAgent;
import dev.asf.agentexecution.core.InMemoryReleases;
import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.knowledge.api.ArtifactType;
import dev.asf.knowledge.api.ArtifactTypes;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PublishAgentVersionsCommandHandlerTest {

    private static final Map<String, Object> SETTINGS = Map.of("model", "claude", "tools", List.of("write_file"));

    private static final Set<String> PRICED = Set.of("claude");

    private final List<AgentVersion> published = new ArrayList<>();

    private final AgentVersionRepository repository = new AgentVersionRepository() {
        @Override
        public Optional<AgentVersion> find(String role, AgentVersionNumber number) {
            return published.stream()
                    .filter(version -> version.role().equals(role) && version.number().equals(number))
                    .findFirst();
        }

        @Override
        public void add(List<AgentVersion> versions) {
            published.addAll(versions);
        }

        @Override
        public List<AgentVersion> all() {
            return published;
        }
    };

    private final InMemoryReleases releases = new InMemoryReleases();

    /** The artifact types that are published. */
    private final Set<String> publishedTypes = new java.util.HashSet<>(Set.of("report@1.0.0", "report@2.0.0"));

    private final ArtifactTypes types = (type, version) -> publishedTypes.contains(type + "@" + version)
            ? Optional.of(new ArtifactType(type, version, "{}"))
            : Optional.empty();

    private final PublishAgentVersionsCommandHandler handler = new PublishAgentVersionsCommandHandler(
            repository, releases, PRICED, types, Clock.systemUTC());

    @Test
    void publishesWithTheDefaultLimitAndEffort() {
        assertTrue(publish(agent("coder", "1.0.0", SETTINGS)).isSuccess());

        var version = published.getFirst();
        assertEquals(500, version.callLimit());
        assertEquals("high", version.effort());
        assertEquals(List.of("write_file"), version.tools());
        assertEquals("You code.", version.prompt());
    }

    @Test
    void aVersionThatNamesNoTypeProducesTheReportOfBeforeTypesExisted() {
        publish(agent("coder", "1.0.0", SETTINGS));

        assertEquals(new ProducedType("report", "1.0.0"), published.getFirst().produces());
    }

    @Test
    void readsWhetherTheChangesOfAVersionAreCollected() {
        var discards = new LinkedHashMap<>(SETTINGS);
        discards.put("changes", "discard");

        publish(agent("coder", "1.0.0", SETTINGS), agent("reviewer", "1.0.0", discards));

        assertEquals(
                List.of(ChangePolicy.COLLECT, ChangePolicy.DISCARD),
                published.stream().map(AgentVersion::changes).toList());
    }

    @Test
    void refusesAnUnknownValueForTheChangesAndNamesTheFolder() {
        for (Object value : List.of("keep", "Discard", true)) {
            var settings = new LinkedHashMap<String, Object>(SETTINGS);
            settings.put("changes", value);

            var response = publish(agent("coder", "1.0.0", SETTINGS), agent("reviewer", "1.0.0", settings));

            assertFalse(response.isSuccess());
            assertEquals("agents/reviewer/1.0.0: changes must be collect or discard", response.getResponse());
            assertTrue(published.isEmpty());
        }
    }

    @Test
    void readsTheContextLimitWhichIsNoneWhenAbsent() {
        var context = new LinkedHashMap<>(SETTINGS);
        context.put("context", Map.of("tokens", 1_000));
        var largest = new LinkedHashMap<>(SETTINGS);
        largest.put("context", Map.of("tokens", 50_000));

        publish(agent("coder", "1.0.0", SETTINGS), agent("reviewer", "1.0.0", context),
                agent("tester", "1.0.0", largest));

        assertEquals(
                List.of(0, 1_000, 50_000),
                published.stream().map(AgentVersion::contextTokens).toList());
    }

    @Test
    void refusesAContextLimitOutOfRangeAndNamesTheFolder() {
        for (Object context : List.<Object>of(
                Map.of("tokens", 999),
                Map.of("tokens", 50_001),
                Map.of("tokens", 0),
                Map.of("tokens", 2_000.5),
                Map.of("tokens", "8000"),
                Map.of(),
                Map.of("tokens", 8_000, "files", 3),
                8_000)) {
            var settings = new LinkedHashMap<String, Object>(SETTINGS);
            settings.put("context", context);

            var response = publish(agent("coder", "1.0.0", SETTINGS), agent("reviewer", "1.0.0", settings));

            assertFalse(response.isSuccess(), context.toString());
            assertTrue(response.getResponse().toString().startsWith("agents/reviewer/1.0.0: "),
                    response.getResponse().toString());
            assertTrue(published.isEmpty());
        }
    }

    @Test
    void readsTheTypeAVersionProduces() {
        var settings = new LinkedHashMap<>(SETTINGS);
        settings.put("produces", Map.of("type", "report", "version", "2.0.0"));

        assertTrue(publish(agent("coder", "1.1.0", settings)).isSuccess());

        assertEquals(new ProducedType("report", "2.0.0"), published.getFirst().produces());
    }

    @Test
    void refusesATypeThatIsNotPublishedAndPublishesNothing() {
        var settings = new LinkedHashMap<>(SETTINGS);
        settings.put("produces", Map.of("type", "sketch", "version", "1.0.0"));

        var response = publish(agent("tester", "1.0.0", SETTINGS), agent("coder", "1.1.0", settings));

        assertFalse(response.isSuccess());
        assertTrue(String.valueOf(response.getResponse()).contains("coder@1.1.0 produces sketch@1.0.0"));
        assertTrue(published.isEmpty());
    }

    @Test
    void refusesATypeVersionThatIsNotPublished() {
        var settings = new LinkedHashMap<>(SETTINGS);
        settings.put("produces", Map.of("type", "report", "version", "9.0.0"));

        assertFalse(publish(agent("coder", "1.1.0", settings)).isSuccess());
    }

    @Test
    void refusesAMalformedProduces() {
        var settings = new LinkedHashMap<>(SETTINGS);
        settings.put("produces", Map.of("type", "report"));

        assertFalse(publish(agent("coder", "1.1.0", settings)).isSuccess());
    }

    @Test
    void readsTheLimitAndTheRules() {
        publish(agent("coder", "1.0.0", Map.of(
                "model", "claude",
                "effort", "low",
                "tools", List.of("write_file"),
                "limits", Map.of("calls", 3),
                "rules", List.of(rule("write_file", "path", List.of(".github/**"))))));

        var version = published.getFirst();
        assertEquals("low", version.effort());
        assertEquals(3, version.callLimit());
        assertEquals(List.of(new AgentRule("write_file", "path", List.of(".github/**"))), version.rules());
    }

    @Test
    void comparesVersionsByNumber() {
        var catalogue = new AgentCatalogue(
                List.of(agent("coder", "1.9.0", SETTINGS), agent("coder", "1.10.0", SETTINGS)), PRICED);

        assertEquals(Optional.of(new AgentVersionNumber(1, 10, 0)), catalogue.highest("coder"));
        assertEquals(Optional.empty(), catalogue.highest("tester"));
    }

    @Test
    void publishesNothingOfInvalidDefinitions() {
        var rules = List.of(
                rule("write_file", "pth", List.of("a")),
                rule("wrte_file", "path", List.of("a")),
                rule("write_file", "path", List.of()),
                rule("write_file", "path", List.of(" ")),
                Map.of("tool", "write_file", "deny", List.of("a")),
                Map.of("tool", "write_file", "argument", "path", "denny", List.of("a")));
        var settings = new ArrayList<Object>(List.of(
                Map.of("model", "claude", "tools", List.of("wrte_file")),
                Map.of("tools", List.of("write_file")),
                Map.of("model", " ", "tools", List.of()),
                Map.of("model", "claude"),
                Map.of("model", "claude", "tools", List.of(), "temperature", 1),
                Map.of("model", "claude", "tools", List.of(), "effort", "huge"),
                Map.of("model", "claude", "tools", List.of(), "limits", Map.of("calls", 0)),
                Map.of("model", "claude", "tools", List.of(), "limits", Map.of("calls", "many")),
                "model: claude"));
        rules.forEach(rule -> settings.add(
                Map.of("model", "claude", "tools", List.of("write_file"), "rules", List.of(rule))));
        var invalid = new ArrayList<DeclaredAgent>();
        settings.forEach(setting -> invalid.add(agent("tester", "1.0.0", setting)));
        invalid.add(agent("tester", "1.0.0", null));
        invalid.add(new DeclaredAgent("agents/tester/1.0.0", "tester", "1.0.0", SETTINGS, null, "hash"));
        invalid.add(agent("tester", "1.0", SETTINGS));
        invalid.add(agent("tester", "01.0.0", SETTINGS));
        invalid.add(agent("Tester", "1.0.0", SETTINGS));

        for (var definition : invalid) {
            var response = publish(agent("coder", "1.0.0", SETTINGS), definition);

            assertFalse(response.isSuccess(), definition.toString());
            assertTrue(response.getResponse().toString().startsWith(definition.folder() + ": "),
                    response.getResponse().toString());
        }
        assertEquals(List.of(), published);
    }

    @Test
    void namesTheUnknownToolAndArgument() {
        assertTrue(publish(agent("coder", "1.0.0", Map.of("model", "claude", "tools", List.of("deploy"))))
                .getResponse().toString().contains("'deploy'"));
        var response = publish(agent("coder", "1.0.0", Map.of(
                "model", "claude",
                "tools", List.of("write_file"),
                "rules", List.of(rule("write_file", "pth", List.of("a"))))));
        assertTrue(response.getResponse().toString().contains("'write_file' has no argument 'pth'"));
    }

    @Test
    void refusesAModelWithoutAPrice() {
        var response = publish(
                agent("coder", "1.0.0", SETTINGS),
                agent("tester", "1.0.0", Map.of("model", "claude-unpriced", "tools", List.of())));

        assertFalse(response.isSuccess());
        assertEquals(
                "agents/tester/1.0.0: There is no price for the model 'claude-unpriced'", response.getResponse());
        assertEquals(List.of(), published);
    }

    @Test
    void refusesChangedContentOfAPublishedVersionAndPublishesAnUnchangedOneOnce() {
        publish(agent("coder", "1.0.0", SETTINGS));

        var unchanged = publish(agent("coder", "1.0.0", SETTINGS));

        assertEquals(0, unchanged.getResponse());
        var changed = publish(
                new DeclaredAgent("agents/tester/1.0.0", "tester", "1.0.0", SETTINGS, "You test.", "hash"),
                new DeclaredAgent("agents/coder/1.0.0", "coder", "1.0.0", SETTINGS, "You code well.", "other"));
        assertFalse(changed.isSuccess());
        assertEquals(
                "coder@1.0.0 is published with other content. A change needs a new version.",
                changed.getResponse());
        assertEquals(1, published.size());
    }

    @Test
    void releasesTheHighestVersionOfARoleThatHasNoneAndNoLaterOne() {
        publish(agent("coder", "1.9.0", SETTINGS), agent("coder", "1.10.0", SETTINGS));

        publish(agent("coder", "1.9.0", SETTINGS), agent("coder", "1.10.0", SETTINGS),
                agent("coder", "1.11.0", SETTINGS));

        var release = releases.releases.getFirst();
        assertEquals(1, releases.releases.size());
        assertEquals(new AgentVersionNumber(1, 10, 0), release.version());
        assertEquals(null, release.releasedBy());
        assertEquals(3, published.size());
    }

    @Test
    void refusesANewVersionThatDisagreesWithTheReleasedOneAboutTheChanges() {
        var discards = new LinkedHashMap<>(SETTINGS);
        discards.put("changes", "discard");
        publish(agent("reviewer", "1.0.0", discards));

        var response = publish(agent("reviewer", "1.0.0", discards), agent("reviewer", "1.1.0", SETTINGS));

        assertFalse(response.isSuccess());
        assertEquals(
                "reviewer@1.1.0: changes is collect, but discard in the released version 1.0.0 of the role reviewer",
                response.getResponse());
        assertEquals(1, published.size());
    }

    @Test
    void refusesANewFolderWithANumberOfThePortalAndStartsWithOneThatIsPublished() {
        publish(agent("coder", "1.0.0", SETTINGS));

        for (var number : List.of("1.0.1000", "1.0.1001", "2.0.5000")) {
            var refused = publish(agent("coder", "1.0.0", SETTINGS), agent("coder", number, SETTINGS));

            assertFalse(refused.isSuccess());
            assertEquals(
                    "agents/coder/%s: the last number is 1000 or more, which is for versions that people publish without a folder"
                            .formatted(number),
                    refused.getResponse());
        }
        assertEquals(1, published.size());
        assertTrue(publish(agent("coder", "1000.1000.999", SETTINGS)).isSuccess());

        // As a release without this rule left it.
        published.add(new AgentVersion(
                "coder", new AgentVersionNumber(1, 0, 1000), "claude", "high", "You code.", List.of("write_file"), 500,
                List.of(), "hash"));
        assertTrue(publish(agent("coder", "1.0.1000", SETTINGS)).isSuccess());
    }

    private org.albertsanso.commons.command.DomainCommandResponse publish(DeclaredAgent... definitions) {
        return handler.handle(new PublishAgentVersionsCommand(List.of(definitions)));
    }

    private static DeclaredAgent agent(String role, String version, Object settings) {
        return new DeclaredAgent(
                "agents/" + role + "/" + version, role, version, settings, "You code.", "hash");
    }

    private static Map<String, Object> rule(String tool, String argument, List<String> deny) {
        var rule = new LinkedHashMap<String, Object>();
        rule.put("tool", tool);
        rule.put("argument", argument);
        rule.put("deny", deny);
        return rule;
    }
}
