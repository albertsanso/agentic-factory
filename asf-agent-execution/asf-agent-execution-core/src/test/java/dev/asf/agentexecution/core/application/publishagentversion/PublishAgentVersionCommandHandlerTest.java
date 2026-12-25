package dev.asf.agentexecution.core.application.publishagentversion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.AgentDefinitionCheck;
import dev.asf.agentexecution.core.AgentDefinitionCheck.Problem;
import dev.asf.agentexecution.core.InMemoryReleases;
import dev.asf.agentexecution.core.InMemoryVersions;
import dev.asf.agentexecution.core.PublicationRule;
import dev.asf.agentexecution.core.VersionChanges;
import dev.asf.agentexecution.core.VersionDrafts;
import dev.asf.agentexecution.core.VersionPreview;
import dev.asf.agentexecution.core.VersionRejection;
import dev.asf.agentexecution.core.application.checkagentversion.CheckAgentVersionQuery;
import dev.asf.agentexecution.core.application.checkagentversion.CheckAgentVersionQueryHandler;
import dev.asf.agentexecution.core.domain.event.AgentVersionPublishedEvent;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.knowledge.api.ArtifactType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

class PublishAgentVersionCommandHandlerTest {

    private static final VersionChanges NOTHING = new VersionChanges(null, null, null, null, null, null);
    private static final AgentRule RULE = new AgentRule("read_file", "path", List.of("secret/**"));
    private static final AgentVersion BASE = new AgentVersion(
            "reviewer", new AgentVersionNumber(1, 3, 0), "claude", "high", "You review.", List.of("read_file"), 40,
            List.of(RULE), "hash", new ProducedType("report", "2.0.0"), ChangePolicy.DISCARD, 8_000);

    private final InMemoryVersions versions = new InMemoryVersions();
    private final InMemoryReleases releases = new InMemoryReleases();

    private final VersionDrafts drafts = new VersionDrafts(
            versions,
            new AgentDefinitionCheck(Set.of("claude", "claude-small")),
            new PublicationRule(
                    versions.repository(), releases, (type, version) -> Optional.of(new ArtifactType(type, version, "{}"))));

    PublishAgentVersionCommandHandlerTest() {
        folder(BASE);
        releases.add(AgentRelease.initial("reviewer", BASE.number(), Instant.EPOCH));
    }

    @Test
    void takesWhatWasNotChangedFromTheBaseAndRecordsWhoAndWhy() {
        assertEquals("1.3.1000", publish(prompt("You review well.")).getResponse().toString());

        var published = versions.versions.getLast();
        var version = published.version();
        assertEquals("You review well.", version.prompt());
        assertEquals(List.of(RULE), version.rules());
        assertEquals(BASE.produces(), version.produces());
        assertEquals(ChangePolicy.DISCARD, version.changes());
        assertEquals(8_000, version.contextTokens());
        assertEquals(40, version.callLimit());
        assertEquals("claude", version.model());
        assertEquals(BASE.number(), published.base());
        assertEquals("ann", published.publishedBy());
        assertEquals("It reads better", published.publishReason());
        assertEquals(Instant.EPOCH, published.publishedAt());
        assertEquals(VersionApproval.NOT_NEEDED, published.approval());
        var event = assertInstanceOf(AgentVersionPublishedEvent.class, published.getEvents().iterator().next());
        assertEquals(List.of("prompt"), event.changedSettings());
        assertFalse(event.waiting());
        assertEquals("1.3.0", event.base());
    }

    @Test
    void changesEverySettingThatAPersonMayChange() {
        assertTrue(publish(new VersionChanges("New.", "claude-small", "low", List.of(), 7, 0)).isSuccess());

        var version = versions.versions.getLast().version();
        assertEquals("claude-small", version.model());
        assertEquals("low", version.effort());
        assertEquals(List.of(), version.tools());
        assertEquals(7, version.callLimit());
        assertEquals(0, version.contextTokens());
    }

    @Test
    void refusesEachWrongSettingWithItsReasonAndStoresNothing() {
        invalid(prompt("  "), "prompt", "There is no prompt");
        invalid(prompt("x".repeat(100_001)), "prompt",
                "The prompt has 100001 characters, and at most 100000 are allowed");
        invalid(new VersionChanges(null, "claude-unpriced", null, null, null, null), "model",
                "There is no price for the model 'claude-unpriced'");
        invalid(new VersionChanges(null, null, "huge", null, null, null), "effort",
                "effort must be one of low, medium, high, xhigh, max");
        invalid(tools("deploy"), "tools", "There is no tool 'deploy'");
        invalid(tools((String) null), "tools", "Expected a text, not null");
        invalid(new VersionChanges(null, null, null, null, 0, null), "calls", "limits.calls must be a number above zero");
        invalid(new VersionChanges(null, null, null, null, null, 999), "contextTokens",
                "context.tokens must be a whole number from 1000 to 50000");
        assertEquals(1, versions.versions.size());
        assertTrue(publish(prompt("x".repeat(100_000))).isSuccess());
    }

    @Test
    void namesAllProblemsAtOnce() {
        var response = publish(new VersionChanges(" ", "nothing", "huge", List.of("deploy"), -1, 1));

        assertEquals(
                List.of("prompt", "effort", "tools", "calls", "contextTokens", "model"),
                ((VersionRejection.Invalid) response.getResponse())
                        .problems().stream().map(Problem::setting).toList());
    }

    @Test
    void needsAReason() {
        var response = handle("1.3.0", prompt("New."), " ");

        assertEquals(
                new VersionRejection.Invalid(List.of(new Problem("reason", "reason is required"))),
                response.getResponse());
    }

    @Test
    void refusesAnUnknownBase() {
        for (var base : List.of("1.4.0", "one")) {
            assertInstanceOf(VersionRejection.NotFound.class, handle(base, prompt("New."), "why").getResponse());
        }
    }

    @Test
    void refusesOneThatIsEqualToAnyPublishedVersionAndNamesIt() {
        folder(new AgentVersion(
                "reviewer", new AgentVersionNumber(1, 1, 0), "claude", "high", "Old.", List.of("read_file", "edit_file"),
                40, List.of(RULE), "other", BASE.produces(), BASE.changes(), 8_000));

        assertRefused("reviewer@1.3.0 is the same: nothing differs from it", publish(NOTHING));
        assertRefused("reviewer@1.1.0 is the same: nothing differs from it",
                publish(new VersionChanges("Old.", null, null, List.of("edit_file", "read_file", "edit_file"), null, null)));

        // Sent twice.
        assertTrue(publish(prompt("New.")).isSuccess());
        assertRefused("reviewer@1.3.1000 is the same: nothing differs from it", publish(prompt("New.")));
    }

    @Test
    void numbersTheVersionsThatComeFromTheSameMinorVersion() {
        assertEquals("1.3.1000", publish(prompt("One.")).getResponse().toString());
        assertEquals("1.3.1001", publish(prompt("Two.")).getResponse().toString());
        assertEquals("1.3.1002", handle("1.3.1000", prompt("Three."), "why").getResponse().toString());

        folder(new AgentVersion(
                "reviewer", new AgentVersionNumber(1, 4, 0), "claude", "high", "Four.", List.of(), 40, List.of(), "h",
                BASE.produces(), BASE.changes(), 0));
        assertEquals("1.4.1000", handle("1.4.0", prompt("Five."), "why").getResponse().toString());
    }

    @Test
    void triesAgainWithTheNextNumberIfAnotherCameFirst() {
        var raced = new InMemoryVersions() {
            private boolean first = true;

            @Override
            public boolean add(PublishedVersion version) {
                if (first) {
                    first = false;
                    folder("reviewer", "1.3.1000");
                }
                return super.add(version);
            }
        };
        raced.versions.addAll(versions.versions);
        var racedDrafts = new VersionDrafts(
                raced,
                new AgentDefinitionCheck(Set.of("claude")),
                new PublicationRule(raced.repository(), new InMemoryReleases(),
                        (type, version) -> Optional.of(new ArtifactType(type, version, "{}"))));

        var response = new PublishAgentVersionCommandHandler(racedDrafts, raced, Clock.systemUTC())
                .handle(new PublishAgentVersionCommand("reviewer", "1.3.0", prompt("New."), "ann", "why"));

        assertEquals("1.3.1001", response.getResponse().toString());
    }

    @Test
    void waitsForASecondPersonWithAToolThatTheRoleNeverHad() {
        assertTrue(publish(tools("read_file", "write_file")).isSuccess());

        var published = versions.versions.getLast();
        assertEquals(VersionApproval.WAITING, published.approval());
        assertTrue(((AgentVersionPublishedEvent) published.getEvents().iterator().next()).waiting());
        // One that is based on it waits as well.
        assertTrue(handle("1.3.1000", prompt("New."), "why").isSuccess());
        assertEquals(VersionApproval.WAITING, versions.versions.getLast().approval());
    }

    @Test
    void refusesABaseThatDisagreesWithTheReleasedVersionAboutTheChanges() {
        folder(new AgentVersion(
                "reviewer", new AgentVersionNumber(1, 0, 0), "claude", "high", "Old.", List.of(), 40, List.of(), "h"));

        var response = handle("1.0.0", prompt("New."), "why");

        var problem = ((VersionRejection.Invalid) response.getResponse()).problems().getFirst();
        assertNull(problem.setting());
        assertTrue(problem.message().contains("changes is collect, but discard in the released version 1.3.0"));
    }

    @Test
    void theCheckSaysWhatWouldHappenAndStoresNothing() {
        assertEquals(
                new VersionPreview("reviewer", "1.3.0", "1.3.1000", List.of("prompt", "tools"), List.of("write_file"),
                        null, List.of()),
                check(new VersionChanges("New.", "claude", null, List.of("write_file", "read_file"), null, null)));
        assertEquals("1.3.0", check(NOTHING).equalTo());
        assertEquals(List.of(), check(NOTHING).changedSettings());
        var wrong = check(tools("deploy"));
        assertEquals(List.of(new Problem("tools", "There is no tool 'deploy'")), wrong.problems());
        assertEquals(List.of("tools"), wrong.changedSettings());
        assertFalse(new CheckAgentVersionQueryHandler(drafts)
                .handle(new CheckAgentVersionQuery("reviewer", "9.9.9", NOTHING))
                .isSuccess());
        assertEquals(1, versions.versions.size());
    }

    private VersionPreview check(VersionChanges changes) {
        return new CheckAgentVersionQueryHandler(drafts)
                .handle(new CheckAgentVersionQuery("reviewer", "1.3.0", changes))
                .getResponse();
    }

    private void folder(AgentVersion version) {
        versions.versions.add(PublishedVersion.createExisting(
                version, null, null, Instant.EPOCH, null, VersionApproval.NOT_NEEDED, null, null, null));
    }

    private void invalid(VersionChanges changes, String setting, String message) {
        var response = publish(changes);

        assertFalse(response.isSuccess());
        assertEquals(new VersionRejection.Invalid(List.of(new Problem(setting, message))), response.getResponse());
    }

    private static void assertRefused(String reason, DomainCommandResponse response) {
        assertEquals(new VersionRejection.Refused(reason), response.getResponse());
    }

    private DomainCommandResponse publish(VersionChanges changes) {
        return handle("1.3.0", changes, " It reads better ");
    }

    private DomainCommandResponse handle(String base, VersionChanges changes, String reason) {
        return new PublishAgentVersionCommandHandler(drafts, versions, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .handle(new PublishAgentVersionCommand("reviewer", base, changes, "ann", reason));
    }

    private static VersionChanges prompt(String prompt) {
        return new VersionChanges(prompt, null, null, null, null, null);
    }

    private static VersionChanges tools(String... tools) {
        return new VersionChanges(null, null, null, Arrays.asList(tools), null, null);
    }
}
