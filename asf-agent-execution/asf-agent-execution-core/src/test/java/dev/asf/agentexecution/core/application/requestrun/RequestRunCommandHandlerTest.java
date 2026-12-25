package dev.asf.agentexecution.core.application.requestrun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.asf.agentexecution.core.InMemoryCanaries;
import dev.asf.agentexecution.core.InMemoryReleases;
import dev.asf.agentexecution.core.InMemoryVersions;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.FakeMerges;
import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.application.requestproposal.RequestProposalCommand;
import dev.asf.agentexecution.core.application.requestproposal.RequestProposalCommandHandler;
import dev.asf.agentexecution.core.application.requesttrial.RequestTrialCommand;
import dev.asf.agentexecution.core.application.requesttrial.RequestTrialCommandHandler;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.agentexecution.core.domain.model.TaskMergeStatus;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class RequestRunCommandHandlerTest {

    private static final WorkItemId ITEM = new WorkItemId(new UUID(0, 9));
    private static final AgentVersionNumber FIRST = new AgentVersionNumber(1, 0, 0);
    private static final AgentVersionNumber SECOND = new AgentVersionNumber(1, 1, 0);

    private final Map<RunId, Run> runs = new LinkedHashMap<>();
    private final List<AgentPin> pins = new ArrayList<>();

    /** Only what requesting a run uses. */
    private final RunRepository repository = (RunRepository) Proxy.newProxyInstance(
            RunRepository.class.getClassLoader(), new Class<?>[] {RunRepository.class}, (_, method, arguments) -> {
                assertEquals("insertIfAbsent", method.getName());
                var run = (Run) arguments[0];
                runs.putIfAbsent(run.id(), run);
                return null;
            });

    private final AgentPinRepository pinned = new AgentPinRepository() {
        @Override
        public Optional<AgentPin> find(WorkItemId workItemId, String role) {
            return pins.stream()
                    .filter(pin -> pin.workItemId().equals(workItemId) && pin.role().equals(role))
                    .findFirst();
        }

        @Override
        public void pin(AgentPin pin, Consumer<AgentPin> action) {
            if (find(pin.workItemId(), pin.role()).isEmpty()) {
                pins.add(pin);
            }
            action.accept(find(pin.workItemId(), pin.role()).orElseThrow());
        }

        @Override
        public void markRoundsUsed(WorkItemId workItemId, List<String> roles, Instant at) {
            throw new AssertionError("A request for a run marks nothing");
        }

        @Override
        public List<AgentPin> of(WorkItemId workItemId) {
            return pins;
        }
    };

    private final InMemoryReleases releases = new InMemoryReleases();
    private final InMemoryCanaries canaries = new InMemoryCanaries();
    private final FakeArtifacts artifacts = new FakeArtifacts();
    private final FakeMerges merges = new FakeMerges();

    @Test
    void theFirstRunTakesTheReleasedVersionAndLaterOnesKeepIt() {
        release(FIRST);
        var first = new RunId(UUID.randomUUID());
        assertEquals(true, request(first, "coder"));

        release(SECOND);
        var later = new RunId(UUID.randomUUID());
        request(later, "coder");
        // The same run again, as a repeated step requests it.
        request(first, "coder");

        assertEquals(List.of(FIRST, FIRST), runs.values().stream().map(Run::agentVersion).toList());
        assertEquals(List.of(new AgentPin(ITEM, "coder", FIRST)), pins);
        var run = runs.get(first);
        run.claim(Instant.EPOCH, Instant.EPOCH, 3, "hash");
        run.claim(Instant.EPOCH.plus(Duration.ofDays(1)), Instant.MAX, 3, "other");
        assertEquals(2, run.attempt());
        assertEquals(FIRST, run.agentVersion());
    }

    @Test
    void aRoleThatIsNewToTheWorkItemTakesTheReleasedVersion() {
        release(SECOND);
        release(FIRST);

        request(new RunId(UUID.randomUUID()), "coder");

        assertEquals(List.of(new AgentPin(ITEM, "coder", FIRST)), pins);
    }

    @Test
    void requestsNothingForARoleWithoutARelease() {
        release(FIRST);

        assertFalse(request(new RunId(UUID.randomUUID()), "reviewer"));

        assertEquals(Map.of(), runs);
        assertEquals(List.of(), pins);
    }

    private RunStart startOf(RunId id, UUID merge) {
        new RequestRunCommandHandler(repository, pinned, releases, canaries, new StageReports(artifacts), merges)
                .handle(new RequestRunCommand(
                        id, new RunTask(ITEM, "implement", "coder", "demo", "Do it", "T1", null), merge));
        return runs.get(id).task().start();
    }

    private UUID change(int id) {
        artifacts.store(new NewArtifact(
                new UUID(1, id), ITEM, "implement", "change-set", "2.0.0", null, 0,
                Map.of("baseCommit", "abc", "threeWay", "false"), ("diff " + id).getBytes()));
        return new UUID(1, id);
    }

    @Test
    void aRunOfATaskIsPinnedToTheStateOfTheWorkItem() {
        release(FIRST);
        artifacts.store(new NewArtifact(
                new UUID(1, 0), ITEM, "plan", "plan", "1.0.0", null, 1, Map.of("baseCommit", "abc"), "{}".getBytes()));
        var first = new RunId(UUID.randomUUID());
        assertEquals(new RunStart("abc", null, null, null), startOf(first, null));

        var merged = change(1);
        // Requested again after a merge, as a repeated step does: every attempt starts from the same state.
        assertEquals(new RunStart("abc", null, null, null), startOf(first, null));
        assertEquals(merged, startOf(new RunId(UUID.randomUUID()), null).changeSet());
    }

    @Test
    void aRunThatResolvesAConflictStartsFromTheChangeThatTheTaskConflictedWith() {
        release(FIRST);
        var ours = new RunStart("abc", change(1), "sha", null);
        var merge = new UUID(2, 1);
        merges.stored.put(merge, TaskMerge.createExisting(
                merge, ITEM, "implement", "T1", new RunId(UUID.randomUUID()), "demo", TaskMergeStatus.CONFLICT, 1,
                Instant.EPOCH, ours, List.of("a.txt")));

        assertEquals(new RunStart("abc", new UUID(1, 1), "sha", merge), startOf(new RunId(UUID.randomUUID()), merge));
    }

    private void release(AgentVersionNumber version) {
        releases.add(releases.latest("coder")
                .map(latest -> latest.followedBy(version, "ann", "why", false, Instant.EPOCH))
                .orElseGet(() -> AgentRelease.initial("coder", version, Instant.EPOCH)));
    }

    private static final WorkItemId OTHER = new WorkItemId(new UUID(0, 10));

    @Test
    void newWorkOfItsRepositoriesGetsTheCanaryAndOtherWorkTheReleasedVersion() {
        release(FIRST);
        releases.add(AgentRelease.initial("tester", FIRST, Instant.EPOCH));
        var canary = canary();

        request(new RunId(UUID.randomUUID()), ITEM, "coder", "demo");
        request(new RunId(UUID.randomUUID()), ITEM, "tester", "demo");
        request(new RunId(UUID.randomUUID()), OTHER, "coder", "other");

        assertEquals(
                List.of(
                        new AgentPin(ITEM, "coder", SECOND, canary.id()),
                        new AgentPin(ITEM, "tester", FIRST),
                        new AgentPin(OTHER, "coder", FIRST)),
                pins);
        assertEquals(List.of(SECOND, FIRST, FIRST), runs.values().stream().map(Run::agentVersion).toList());
    }

    @Test
    void workKeepsItsVersionWhenACanaryStartsAndWhenItEnds() {
        release(FIRST);
        request(new RunId(UUID.randomUUID()), ITEM, "coder", "demo");
        var canary = canary();
        request(new RunId(UUID.randomUUID()), OTHER, "coder", "demo");

        // Rework of both, before and after the end of the canary.
        request(new RunId(UUID.randomUUID()), ITEM, "coder", "demo");
        canary.withdraw("ann", "why", CanaryFigures.NONE, Instant.EPOCH);
        request(new RunId(UUID.randomUUID()), OTHER, "coder", "demo");
        var later = new WorkItemId(new UUID(0, 11));
        request(new RunId(UUID.randomUUID()), later, "coder", "demo");

        assertEquals(
                List.of(FIRST, SECOND, FIRST, SECOND, FIRST),
                runs.values().stream().map(Run::agentVersion).toList());
        assertEquals(new AgentPin(later, "coder", FIRST), pins.getLast());
    }

    /** Neither is work of a repository that a person chose for the canary. */
    @Test
    void trialsAndProposalsIgnoreCanaries() {
        release(FIRST);
        canary();
        var task = new RunTask(ITEM, "implement", "coder", "demo", "Do it");
        var versions = InMemoryVersions.of("coder", "1.0.0");
        versions.versions.add(InMemoryVersions.published("coder", "1.0.1000", VersionApproval.WAITING));

        new RequestTrialCommandHandler(versions, repository, new RunArtifacts(artifacts))
                .handle(new RequestTrialCommand(new RunId(UUID.randomUUID()), task, "1.0.0", "abc"));
        assertFalse(new RequestTrialCommandHandler(versions, repository, new RunArtifacts(artifacts))
                .handle(new RequestTrialCommand(new RunId(UUID.randomUUID()), task, "1.0.1000", "abc"))
                .isSuccess());
        new RequestProposalCommandHandler(repository, releases)
                .handle(new RequestProposalCommand(new RunId(UUID.randomUUID()), task));

        assertEquals(List.of(FIRST, FIRST), runs.values().stream().map(Run::agentVersion).toList());
        assertEquals(List.of(), pins);
    }

    private AgentCanary canary() {
        var canary = AgentCanary.start(
                "coder", SECOND, List.of("demo"), new CanaryRules(10, 40, 30), BigDecimal.ONE, "ann", "why", false,
                Instant.EPOCH);
        canaries.add(canary);
        return canary;
    }

    private boolean request(RunId id, String role) {
        return request(id, ITEM, role, "demo");
    }

    private boolean request(RunId id, WorkItemId item, String role, String name) {
        var task = new RunTask(item, "implement", role, name, "Do it");
        return new RequestRunCommandHandler(repository, pinned, releases, canaries, new StageReports(artifacts), merges)
                .handle(new RequestRunCommand(id, task))
                .isSuccess();
    }
}
