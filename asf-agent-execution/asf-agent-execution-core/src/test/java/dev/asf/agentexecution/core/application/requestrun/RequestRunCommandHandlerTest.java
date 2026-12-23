package dev.asf.agentexecution.core.application.requestrun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.asf.agentexecution.core.InMemoryReleases;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.lang.reflect.Proxy;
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
        public List<AgentPin> of(WorkItemId workItemId) {
            return pins;
        }
    };

    private final InMemoryReleases releases = new InMemoryReleases();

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

    private void release(AgentVersionNumber version) {
        releases.add(releases.latest("coder")
                .map(latest -> latest.followedBy(version, "ann", "why", false, Instant.EPOCH))
                .orElseGet(() -> AgentRelease.initial("coder", version, Instant.EPOCH)));
    }

    private boolean request(RunId id, String role) {
        var task = new RunTask(ITEM, "implement", role, "demo", "Do it");
        return new RequestRunCommandHandler(repository, pinned, releases)
                .handle(new RequestRunCommand(id, task))
                .isSuccess();
    }
}
