package dev.asf.agentexecution.core.application.findstartingchange;

import dev.asf.platform.kernel.Patch;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.FakeRuns;
import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.RunToken;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FindStartingChangeQueryHandlerTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 2));
    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

    private final FakeArtifacts artifacts = new FakeArtifacts();
    private final FindStartingChangeQueryHandler handler = new FindStartingChangeQueryHandler(
            new FakeRuns(Run.createExisting(
                    RUN,
                    new RunTask(WORK_ITEM, "test", "tester", "demo", "Do it"),
                    new AgentVersionNumber(1, 0, 0),
                    RunStatus.RUNNING,
                    2,
                    CLOCK.instant().plusSeconds(60),
                    RunToken.hash("token"),
                    false,
                    null)),
            new StageReports(artifacts),
            CLOCK);

    @Test
    void servesTheChangesToTheHolderOfTheTokenOfTheAttempt() {
        new RunArtifacts(artifacts).storeImportedChanges(WORK_ITEM, new UUID(1, 1), new RunChanges("abc", Patch.of("diff".getBytes()), false));

        var response = handler.handle(new FindStartingChangeQuery("token", RUN, 2));

        assertEquals(Optional.of(new RunChanges("abc", Patch.of("diff".getBytes()), false)), response.getResponse());
    }

    @Test
    void answersEmptyWhenTheAttemptStartsFromTheRepository() {
        assertEquals(Optional.empty(), handler.handle(new FindStartingChangeQuery("token", RUN, 2)).getResponse());
    }

    @Test
    void refusesAnotherAttemptAnotherRunAndAnotherToken() {
        new RunArtifacts(artifacts).storeImportedChanges(WORK_ITEM, new UUID(1, 1), new RunChanges("abc", Patch.of("diff".getBytes()), false));

        assertFalse(handler.handle(new FindStartingChangeQuery("token", RUN, 1)).isSuccess());
        assertFalse(handler.handle(new FindStartingChangeQuery("token", new RunId(new UUID(0, 9)), 2)).isSuccess());
        assertFalse(handler.handle(new FindStartingChangeQuery("other", RUN, 2)).isSuccess());
        assertTrue(handler.handle(new FindStartingChangeQuery("token", RUN, 2)).isSuccess());
    }
}
