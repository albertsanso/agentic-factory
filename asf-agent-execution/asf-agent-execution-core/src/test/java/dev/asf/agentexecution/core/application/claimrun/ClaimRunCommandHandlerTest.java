package dev.asf.agentexecution.core.application.claimrun;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.agentexecution.core.FakeAgents;
import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.FakeReplays;
import dev.asf.agentexecution.core.FakeRuns;
import dev.asf.agentexecution.core.FakeToolCalls;
import dev.asf.agentexecution.core.RunClaim;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.StageReport;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.knowledge.api.ArtifactType;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class ClaimRunCommandHandlerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final WorkItemId work = new WorkItemId(UUID.randomUUID());
    private final FakeArtifacts artifacts = new FakeArtifacts();
    private final Run repeated = Run.createNew(
            new RunId(UUID.randomUUID()),
            new RunTask(work, "implement", "coder", "demo", "Do it"),
            AgentVersionNumber.parse("1.0.0"));

    private void report(String stage, String text, long secondsAfterNow) {
        var id = UUID.randomUUID();
        artifacts.store(new NewArtifact(
                id, work, stage, "report", "1.0.0", new RunId(UUID.randomUUID()), 1,
                Map.of("agentRole", "tester", "defectsFound", "true"),
                ("{\"output\":\"" + text + "\",\"defectsFound\":true}").getBytes(StandardCharsets.UTF_8)));
        artifacts.times.put(id, NOW.plusSeconds(secondsAfterNow));
    }

    @Test
    void givesAReplayOfAReworkRoundTheDefectsOfThatTimeAndNoLaterReport() {
        report("test", "defects-of-that-time", -10);
        report("review", "written-since", 10);
        var replayId = new RunId(UUID.randomUUID());
        var replay = Run.createReplay(
                replayId,
                new RunTask(
                        new WorkItemId(replayId.value()), "implement", "coder", "demo", "Do it", null,
                        new RunStart("abc", null, null, null)),
                AgentVersionNumber.parse("1.0.0"),
                repeated.id(),
                "ops");
        var replays = new FakeReplays();
        replays.requestedAt = NOW;
        var runs = new FakeRuns(replay) {
            @Override
            public Optional<Run> find(RunId id) {
                return id.equals(repeated.id()) ? Optional.of(repeated) : super.find(id);
            }

            @Override
            public Optional<Run> updateNextClaimable(Instant now, int maxAttempts, Consumer<Run> change) {
                change.accept(run);
                return Optional.of(run);
            }
        };

        var response = new ClaimRunCommandHandler(
                        runs,
                        new FakeAgents(),
                        new FakeToolCalls(),
                        new StageReports(artifacts),
                        (type, version) -> Optional.of(new ArtifactType(type, version, "{}")),
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        Duration.ofMinutes(1),
                        3,
                        RunTimeline.NONE,
                        replays)
                .handle(new ClaimRunCommand());

        var claim = (RunClaim) response.getResponse();
        assertEquals(
                java.util.List.of("defects-of-that-time"),
                claim.previous().stream().map(StageReport::output).toList());
    }
}
