package dev.asf.agentexecution.core.application.findtokengrant;

import dev.asf.platform.kernel.Patch;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.FakeAgents;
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
import java.time.Clock;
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
    private final FindTokenGrantQueryHandler handler = new FindTokenGrantQueryHandler(
            new FakeRuns(Run.createExisting(
                    RUN,
                    new RunTask(WORK_ITEM, "test", "tester", "demo", "Do it"),
                    new AgentVersionNumber(1, 0, 0),
                    RunStatus.RUNNING,
                    1,
                    CLOCK.instant().plusSeconds(60),
                    RunToken.hash("token"),
                    false,
                    null)),
            agents,
            new StageReports(artifacts),
            CLOCK);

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

    private TokenGrant grant() {
        return handler.handle(new FindTokenGrantQuery("token")).getResponse();
    }
}
