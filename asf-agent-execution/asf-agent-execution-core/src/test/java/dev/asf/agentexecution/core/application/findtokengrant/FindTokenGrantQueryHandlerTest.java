package dev.asf.agentexecution.core.application.findtokengrant;

import dev.asf.platform.kernel.Patch;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.ExternalToolOffer;
import dev.asf.agentexecution.core.ExternalToolOffers;
import dev.asf.agentexecution.core.FakeAgents;
import dev.asf.agentexecution.core.InMemoryExternalTools;
import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.toolgateway.api.ToolServer;
import dev.asf.toolgateway.api.ToolServers;
import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.FakeRuns;
import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.RunToken;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.TokenGrant;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FindTokenGrantQueryHandlerTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 2));
    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

    private final FakeArtifacts artifacts = new FakeArtifacts();
    private final FakeAgents agents = new FakeAgents();
    private String repository = "demo";
    private final InMemoryExternalTools externalTools = new InMemoryExternalTools();
    private final ToolServers servers = new ToolServers(Map.of(
            "docs",
            new ToolServer(
                    "docs", URI.create("https://docs.test/mcp"), null, Set.of("demo"), List.of("search"),
                    Duration.ofSeconds(1))));

    @Test
    void namesTheStartingChangeSetWithoutHoldingItsContent() {
        new RunArtifacts(artifacts).storeImportedChanges(WORK_ITEM, new UUID(1, 1), new RunChanges("abc", Patch.of("diff".getBytes()), true));
        artifacts.contentReads = 0;

        var grant = grant();

        assertEquals("abc", grant.start().baseCommit());
        assertTrue(grant.start().threeWay());
        assertEquals(64, grant.start().sha256().length());
        // The record has no field for the patch; and the grant did not even read it.
        assertEquals(0, artifacts.contentReads);
    }

    @Test
    void hasNoStartWhenNoStageProducedChanges() {
        assertNull(grant().start());
    }

    @Test
    void namesTheContextLimitOfTheVersionOfTheRun() {
        assertEquals(0, grant().contextTokens());

        agents.contextTokens = 8_000;

        assertEquals(8_000, grant().contextTokens());
    }

    @Test
    void saysOfEachExternalToolWhetherItIsOffered() {
        agents.tools = List.of("read_file", "docs__search", "docs__delete", "wiki__page");

        assertEquals("Its server has not listed it yet", withheld("docs__search"));
        assertEquals("It is not configured", withheld("docs__delete"));
        assertEquals("It is not configured", withheld("wiki__page"));

        var digest = externalTools.seen("docs", "search", "query");
        assertEquals("It waits for approval", withheld("docs__search"));

        externalTools.approve("docs__search", digest);
        assertEquals(new ExternalToolOffer("docs__search", digest, null), offer("docs__search"));
        assertEquals(3, grant().externalTools().size());

        externalTools.seen("docs", "search", "other");
        assertEquals("Its description or schema changed and waits for approval", withheld("docs__search"));

        externalTools.seen("docs", "search", "query");
        assertEquals(digest, offer("docs__search").digest());

        externalTools.withdraw("docs__search");
        assertEquals("Its approval was withdrawn", withheld("docs__search"));
    }

    @Test
    void withholdsAToolFromARunOfAnotherRepositoryOrWithout() {
        agents.tools = List.of("docs__search");
        externalTools.approve("docs__search", externalTools.seen("docs", "search", "query"));

        repository = "billing";
        assertEquals("The server 'docs' is not configured for the repository 'billing'", withheld("docs__search"));

        repository = null;
        assertEquals("A run without a repository gets no external tools", withheld("docs__search"));
    }

    @Test
    void withholdsAToolThatARuleOfTheVersionCannotCover() {
        agents.tools = List.of("docs__search");
        externalTools.approve("docs__search", externalTools.seen("docs", "search", "query"));
        agents.rules = List.of(new AgentRule("docs__search", "query", List.of("secret")));
        assertNull(offer("docs__search").withheld());

        agents.rules = List.of(new AgentRule("docs__search", "space", List.of("secret")));

        assertTrue(withheld("docs__search").contains("'space'"));
    }

    @Test
    void readsNoExternalToolForAVersionWithoutOne() {
        agents.tools = List.of("read_file");

        assertEquals(List.of(), grant().externalTools());
        assertEquals(0, externalTools.reads);
    }

    private String withheld(String tool) {
        return offer(tool).withheld();
    }

    private ExternalToolOffer offer(String tool) {
        return grant().externalTools().stream()
                .filter(offer -> offer.name().equals(tool))
                .findFirst()
                .orElseThrow();
    }

    private TokenGrant grant() {
        var handler = new FindTokenGrantQueryHandler(
                new FakeRuns(Run.createExisting(
                        RUN,
                        new RunTask(WORK_ITEM, "test", "tester", repository, "Do it"),
                        new AgentVersionNumber(1, 0, 0),
                        RunStatus.RUNNING,
                        1,
                        CLOCK.instant().plusSeconds(60),
                        RunToken.hash("token"),
                        false,
                        null)),
                agents,
                new StageReports(artifacts),
                new ExternalToolOffers(servers, externalTools),
                CLOCK);
        return handler.handle(new FindTokenGrantQuery("token")).getResponse();
    }
}
