package dev.asf.preview.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.api.BranchHead;
import dev.asf.execution.api.ApplicationRequest;
import dev.asf.execution.api.ApplicationResponse;
import dev.asf.execution.api.ApplicationStart;
import dev.asf.execution.api.ApplicationStarted;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.domain.model.Preview;
import dev.asf.preview.core.domain.model.PreviewRule;
import dev.asf.preview.core.domain.model.PreviewState;
import dev.asf.preview.core.domain.model.PreviewVersion;
import dev.asf.preview.core.domain.port.PreviewRepository;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** The sweep's step, with a stand-in for execution. */
class PreviewAdvanceTest {

    private static final UUID ID = new UUID(0, 9);

    private final Fakes fakes = new Fakes();
    private final Execution execution = new Execution();
    private final Previews previews = new Previews();
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };
    private PreviewRule rule =
            new PreviewRule(List.of("make"), List.of("run"), 8080, "/", Duration.ofMinutes(2));

    @Test
    void buildsStartsAndRuns() {
        start();

        advance();

        assertEquals(PreviewState.RUNNING, preview().state());
        assertEquals(1, execution.alive.size());
        var spec = execution.created.getFirst();
        assertEquals(8080, spec.application().port());
        assertEquals(Duration.ofHours(4).plusMinutes(5), spec.application().lifetime());
        assertEquals(List.of("make"), execution.commands);
    }

    @Test
    void replacesTheVersionAndRemovesTheOldOneOnceTheNewIsReady() {
        running();
        fakes.status = WorkItemStatus.IN_REVIEW;
        fakes.head = new BranchHead("head-2", false);

        advance();

        assertEquals(PreviewState.RUNNING, preview().state());
        assertEquals(2, preview().answering().orElseThrow().number());
        advance();
        assertEquals(1, execution.alive.size());
        assertTrue(preview().toRemove().isEmpty());
    }

    @Test
    void aNewVersionThatFailsRemovesBothAndSaysWhy() {
        running();
        fakes.status = WorkItemStatus.IN_REVIEW;
        fakes.head = new BranchHead("head-2", false);
        execution.outcome = ApplicationStarted.Outcome.ENDED;

        advance();
        advance();

        assertEquals(PreviewState.FAILED, preview().state());
        assertEquals("The application ended with exit code 1", preview().reason());
        assertEquals("boom", preview().latest().output());
        assertTrue(execution.alive.isEmpty());
    }

    @Test
    void aBuildThatFailsIsReportedAsOne() {
        execution.buildExit = 2;
        start();

        advance();

        assertEquals(PreviewState.FAILED, preview().state());
        assertEquals("The build failed with exit code 2", preview().reason());
    }

    @Test
    void aLostSandboxFailsIt() {
        running();
        execution.alive.clear();

        advance();

        assertEquals(PreviewState.FAILED, preview().state());
        assertEquals("The sandbox of the preview is gone", preview().reason());
    }

    @Test
    void aRemovalThatFailsIsTriedAgain() {
        running();
        previews.update(ID, preview -> preview.end("stopped", "ann"));
        execution.failsToDestroy = true;

        advance();
        assertEquals(PreviewState.ENDING, preview().state());

        execution.failsToDestroy = false;
        advance();

        assertEquals(PreviewState.ENDED, preview().state());
        assertTrue(execution.alive.isEmpty());
    }

    @Test
    void endsAtItsTimeAlsoWhenTheFactoryWasNotRunning() {
        running();
        now = now.plus(Duration.ofHours(5));

        advance();
        advance();

        assertEquals(PreviewState.ENDED, preview().state());
        assertEquals("Its time is over", preview().reason());
        assertTrue(execution.alive.isEmpty());
    }

    @Test
    void aMergeThatComesBeforeItIsReadyLeavesNothing() {
        start();
        execution.duringStart = () -> previews.update(ID, preview -> preview.end("The work ended", null));

        advance();
        advance();

        assertEquals(PreviewState.ENDED, preview().state());
        assertTrue(execution.alive.isEmpty());
    }

    @Test
    void theWorkItemEndsItAlsoWithoutAnEvent() {
        running();
        fakes.status = WorkItemStatus.DONE;

        advance();

        assertEquals(PreviewState.ENDED, preview().state());
    }

    @Test
    void startsAgainLaterWhileThereIsNoSandbox() {
        execution.failure = new SandboxException(SandboxException.Reason.UNAVAILABLE, "down");
        start();

        advance();
        assertEquals(PreviewState.STARTING, preview().state());

        execution.failure = null;
        advance();

        assertEquals(PreviewState.RUNNING, preview().state());
    }

    @Test
    void aRefusedSandboxFailsItWithTheReason() {
        execution.failure = new SandboxException(SandboxException.Reason.REJECTED, "There is no purpose PREVIEW");
        start();

        advance();

        assertEquals("There is no purpose PREVIEW", preview().reason());
    }

    @Test
    void storesTheRequestsThatLeft() {
        running();
        execution.egress = List.of(new EgressRequest(1, now, "other.test", 443, "REFUSED", "NOT_LISTED"));

        advance();

        assertTrue(previews.egress.contains("1 other.test"), previews.egress.toString());
    }

    private void start() {
        previews.insert(
                Preview.start(
                        ID, Fakes.WORK, "demo", "ann", PreviewVersion.ofChange(Fakes.CHANGE.digest()), now,
                        Duration.ofHours(4)),
                2);
    }

    private void running() {
        start();
        advance();
    }

    private void advance() {
        var versions = fakes.versions();
        new PreviewAdvance(
                        previews, fakes.workItems(), versions, _ -> Optional.ofNullable(rule),
                        new Launcher(execution, previews, clock), execution, clock)
                .advance(ID);
    }

    private Preview preview() {
        return previews.stored;
    }

    private static final class Previews implements PreviewRepository {

        private Preview stored;
        final Set<String> egress = new LinkedHashSet<>();

        @Override
        public Outcome insert(Preview preview, int limit) {
            stored = preview;
            return Outcome.CREATED;
        }

        @Override
        public Optional<Preview> find(UUID id) {
            return Optional.of(stored);
        }

        @Override
        public Optional<Preview> findLive(WorkItemId workItemId) {
            return Optional.ofNullable(stored).filter(p -> p.state().isLive());
        }

        @Override
        public Optional<Preview> findLatest(WorkItemId workItemId) {
            return Optional.ofNullable(stored);
        }

        @Override
        public boolean update(UUID id, Consumer<Preview> change) {
            change.accept(stored);
            return true;
        }

        @Override
        public Optional<UUID> claim(Instant now, Duration lease) {
            return Optional.of(ID);
        }

        @Override
        public void renew(UUID id, Instant until) {}

        @Override
        public void release(UUID id, Instant next) {}

        @Override
        public void recordEgress(UUID id, int generation, List<EgressRequest> requests) {
            requests.forEach(r -> egress.add(generation + " " + r.host()));
        }
    }

    private static final class Execution implements SandboxApi {

        final Set<SandboxId> alive = new LinkedHashSet<>();
        final List<SandboxSpec> created = new ArrayList<>();
        final List<String> commands = new ArrayList<>();
        ApplicationStarted.Outcome outcome = ApplicationStarted.Outcome.READY;
        int buildExit;
        boolean failsToDestroy;
        SandboxException failure;
        Runnable duringStart = () -> {};
        List<EgressRequest> egress = List.of();

        @Override
        public void create(SandboxSpec spec) {
            if (failure != null) {
                throw failure;
            }
            created.add(spec);
            alive.add(spec.id());
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            commands.add(command.arguments().getFirst());
            return new CommandResult(buildExit, "", "", false, false, List.of());
        }

        @Override
        public ApplicationStarted startApplication(SandboxId id, ApplicationStart start) {
            duringStart.run();
            return new ApplicationStarted(
                    outcome, outcome == ApplicationStarted.Outcome.ENDED ? 1 : null, "boom");
        }

        @Override
        public ApplicationResponse request(SandboxId id, ApplicationRequest request) {
            if (!alive.contains(id)) {
                throw new SandboxException(SandboxException.Reason.LOST, "gone");
            }
            return new ApplicationResponse(200, List.of(), new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            return Optional.empty();
        }

        @Override
        public List<EgressRequest> egress(SandboxId id) {
            return egress;
        }

        @Override
        public void destroy(SandboxId id) {
            if (failsToDestroy) {
                throw new SandboxException(SandboxException.Reason.UNAVAILABLE, "down");
            }
            alive.remove(id);
        }

        @Override
        public List<String> repositories() {
            return List.of("demo");
        }
    }
}
