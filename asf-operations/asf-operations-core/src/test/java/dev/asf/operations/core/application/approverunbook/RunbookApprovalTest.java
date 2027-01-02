package dev.asf.operations.core.application.approverunbook;

import dev.asf.operations.core.application.publishrunbooks.PublishRunbooksCommand;
import dev.asf.operations.core.application.publishrunbooks.PublishRunbooksCommandHandler;
import dev.asf.operations.core.domain.model.Runbook;
import dev.asf.operations.core.domain.model.RunbookAction;
import dev.asf.operations.core.domain.port.RunbookRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The scenario of "Runbooks are approved". */
class RunbookApprovalTest {

    private final Map<String, Runbook> stored = new LinkedHashMap<>();
    private final RunbookRepository runbooks = new RunbookRepository() {
        @Override
        public Optional<Runbook> find(String name, String version) {
            return Optional.ofNullable(stored.get(name + version));
        }

        @Override
        public List<Runbook> all() {
            return List.copyOf(stored.values());
        }

        @Override
        public boolean add(Runbook runbook) {
            return stored.putIfAbsent(runbook.name() + runbook.version(), runbook) == null;
        }

        @Override
        public void approve(Runbook runbook) {}
    };
    private final PublishRunbooksCommandHandler publish = new PublishRunbooksCommandHandler(runbooks);

    private static Runbook shop(String version, String input) {
        return Runbook.of("shop", version, "shop", List.of(new RunbookAction(
                "rollback", RunbookAction.Kind.ROLLBACK, "Go back", "deploy.yml", "main", Map.of("commit", input))));
    }

    @Test
    void theApprovedEarlierVersionCountsUntilTheNewOneIsApproved() {
        publish.handle(new PublishRunbooksCommand(List.of(shop("1.0.0", "${previousCommit}"))));
        stored.get("shop1.0.0").approve("sam", "read it", Instant.EPOCH);
        publish.handle(new PublishRunbooksCommand(List.of(shop("1.10.0", "${deployedCommit}"))));

        assertEquals("1.0.0", Runbook.counting(runbooks.all(), "shop").getFirst().version());

        stored.get("shop1.10.0").approve("sam", "read it", Instant.EPOCH);
        assertEquals("1.10.0", Runbook.counting(runbooks.all(), "shop").getFirst().version());
    }

    @Test
    void aPublishedVersionNeverChanges() {
        publish.handle(new PublishRunbooksCommand(List.of(shop("1.0.0", "a"))));

        assertTrue(publish.handle(new PublishRunbooksCommand(List.of(shop("1.0.0", "a")))).isSuccess());
        assertFalse(publish.handle(new PublishRunbooksCommand(List.of(shop("1.0.0", "b")))).isSuccess());
    }

    @Test
    void noInputTakesAnythingButAKnownPlaceholder() {
        assertThrows(IllegalArgumentException.class, () -> shop("1.0.0", "${alert}"));
        assertThrows(IllegalArgumentException.class, () -> shop("1.0.0", "v-${previousCommit}"));
    }
}
