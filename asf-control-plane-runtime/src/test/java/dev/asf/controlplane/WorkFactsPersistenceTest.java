package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.PullRequestOutcome;
import dev.asf.changedelivery.api.PullRequestOutcome.Ending;
import dev.asf.governance.api.GateRecords;
import dev.asf.governance.api.WorkHistory;
import dev.asf.governance.api.WorkHistory.EndedWork;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** What figures about work read from governance and change delivery, for many work items at once, in the database. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class WorkFactsPersistenceTest {

    private static final Instant FROM = Instant.parse("2020-03-01T00:00:00Z");
    private static final Instant UNTIL = Instant.parse("2020-03-08T00:00:00Z");

    @TestConfiguration
    static class Database {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }
    }

    @TempDir
    static Path directory;

    private static Identities identities;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
        }
        return identities;
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add(
                "asf.service-key-file",
                () -> identities().keyFile(dev.asf.platform.security.ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
        registry.add("asf.workflows-dir", () -> TwoStageWorkflows.in(directory));
    }

    @Autowired
    private WorkHistory history;

    @Autowired
    private GateRecords gates;

    @Autowired
    private ChangeDeliveryApi delivery;

    @Autowired
    private JdbcClient jdbc;

    // ---- when work ended and was blocked

    @Test
    void aPeriodHoldsItsStartAndNotItsEnd() {
        var before = entry("WorkItemDone", FROM.minusMillis(1));
        var first = entry("WorkItemDone", FROM);
        var cancelled = entry("WorkItemCancelled", FROM.plusSeconds(60));
        var last = entry("WorkItemDone", UNTIL.minusMillis(1));
        var after = entry("WorkItemDone", UNTIL);
        entry("WorkItemBlocked", FROM.plusSeconds(30));

        assertThat(history.ended(FROM, UNTIL))
                .containsExactly(
                        new EndedWork(first, FROM, true),
                        new EndedWork(cancelled, FROM.plusSeconds(60), false),
                        new EndedWork(last, UNTIL.minusMillis(1), true))
                .extracting(EndedWork::workItemId)
                .doesNotContain(before, after);
    }

    @Test
    void workThatWasBlockedTwiceWaitsSinceTheLastTime() {
        var twice = entry("WorkItemBlocked", FROM.plusSeconds(1));
        entry(twice, "WorkItemBlocked", FROM.plusSeconds(100));
        entry(twice, "WorkItemActionTaken", FROM.plusSeconds(50));
        var never = entry("IntentReceived", FROM);
        var unknown = new WorkItemId(UUID.randomUUID());
        entry("WorkItemBlocked", FROM.plusSeconds(200));

        assertThat(history.lastBlocked(List.of(twice, never, unknown)))
                .isEqualTo(Map.of(twice, FROM.plusSeconds(100)));
        assertThat(history.lastBlocked(List.of())).isEmpty();
    }

    @Test
    void theEndOfGivenWorkItemsIsFoundWheneverItWas() {
        // Outside the period of the test above, whose rows are in the same journal.
        var later = UNTIL.plusSeconds(1_000_000);
        var done = entry("WorkItemDone", FROM.minusSeconds(1_000_000));
        var cancelled = entry("WorkItemCancelled", later);
        entry("WorkItemDone", later);
        var open = entry("WorkItemBlocked", FROM);
        // From before the journal existed.
        var unknown = work();

        assertThat(history.ended(List.of(done, cancelled, open, unknown)))
                .containsExactlyInAnyOrder(
                        new EndedWork(done, FROM.minusSeconds(1_000_000), true),
                        new EndedWork(cancelled, later, false));
        assertThat(history.ended(List.of())).isEmpty();
    }

    @Test
    void everyReworkRoundOfAWorkItemIsCounted() {
        var several = entry("ReworkRoundStarted", FROM);
        entry(several, "ReworkRoundStarted", FROM.plusSeconds(1));
        // A retry starts the counter of the work item again, and not this one.
        entry(several, "WorkItemActionTaken", FROM.plusSeconds(2));
        entry(several, "ReworkRoundStarted", FROM.plusSeconds(3));
        var none = entry("WorkItemDone", UNTIL.plusSeconds(1_000_000));
        var unknown = work();
        entry("ReworkRoundStarted", FROM);

        assertThat(history.reworkRounds(List.of(several, none, unknown))).isEqualTo(Map.of(several, 3));
        assertThat(history.reworkRounds(List.of())).isEmpty();
    }

    // ---- requests for changes at gates

    @Test
    void onlyARequestForChangesToTheChangeCountsAlsoAfterALaterApproval() {
        var specification = work();
        gate(specification, "SPECIFICATION", "CHANGES_REQUESTED");
        gate(specification, "CHANGE", "APPROVED");
        var approved = work();
        gate(approved, "CHANGE", "APPROVED");
        var returned = work();
        gate(returned, "CHANGE", "CHANGES_REQUESTED");
        gate(returned, "CHANGE", "APPROVED");
        var open = work();
        gate(open, "CHANGE", "OPEN");
        var notAskedFor = work();
        gate(notAskedFor, "CHANGE", "CHANGES_REQUESTED");

        assertThat(gates.returned(List.of(specification, approved, returned, open))).isEqualTo(Set.of(returned));
        assertThat(gates.returned(List.of())).isEmpty();
    }

    // ---- how pull requests ended

    @Test
    void eachPullRequestTellsHowItEnded() {
        var clean = changeSet("MERGED", 1, false);
        var changed = changeSet("MERGED", 2, true);
        var reviewed = changeSet("MERGED", 3, false);
        feedback(reviewed, 0, "CHECKS");
        feedback(reviewed, 1, "REVIEW,CONFLICT");
        var checksOnly = changeSet("MERGED", 4, false);
        feedback(checksOnly, 0, "CHECKS");
        var closed = changeSet("CLOSED", 5, null);
        var none = work();

        var outcomes = delivery.outcomes(List.of(clean, changed, reviewed, checksOnly, closed, none));

        assertThat(outcomes)
                .isEqualTo(Map.of(
                        clean, new PullRequestOutcome(Ending.MERGED, false, false, "https://example.test/1"),
                        changed, new PullRequestOutcome(Ending.MERGED, false, true, "https://example.test/2"),
                        reviewed, new PullRequestOutcome(Ending.MERGED, true, false, "https://example.test/3"),
                        checksOnly, new PullRequestOutcome(Ending.MERGED, false, false, "https://example.test/4"),
                        closed, new PullRequestOutcome(Ending.CLOSED, false, null, "https://example.test/5")));
        assertThat(delivery.outcomes(List.of())).isEmpty();
    }

    @Test
    void whatHasNotEndedAndAnEmptyChangeHaveNoEnding() {
        for (var status : List.of("REQUESTED", "OPEN", "FAILED", "WITHDRAWN", "REVISING", "EMPTY")) {
            var workItem = changeSet(status, null, null);

            assertThat(delivery.outcomes(List.of(workItem)))
                    .as(status)
                    .isEqualTo(Map.of(workItem, new PullRequestOutcome(Ending.NONE, false, null, null)));
        }
    }

    @Test
    void aMergeFromBeforeItWasRecordedIsUnknownUnlessAuthorsAreKnown() {
        var unknown = changeSet("MERGED", 6, null);
        var known = changeSet("MERGED", 7, null);
        jdbc.sql("insert into change_delivery.change_set_author (work_item_id, author) values (?, 'alice')")
                .param(known.value())
                .update();

        var outcomes = delivery.outcomes(List.of(unknown, known));

        assertThat(outcomes.get(unknown).peopleCommitted()).isNull();
        assertThat(outcomes.get(known).peopleCommitted()).isTrue();
    }

    // ---- helpers

    private static WorkItemId work() {
        return new WorkItemId(UUID.randomUUID());
    }

    private WorkItemId entry(String type, Instant at) {
        var workItem = work();
        entry(workItem, type, at);
        return workItem;
    }

    private void entry(WorkItemId workItem, String type, Instant at) {
        jdbc.sql("""
                        insert into governance.audit_entry (event_id, recorded_at, type, work_item_id, detail)
                        values (?, ?, ?, ?, '{}')""")
                .params(UUID.randomUUID(), Timestamp.from(at), type, workItem.value())
                .update();
    }

    private void gate(WorkItemId workItem, String subject, String status) {
        jdbc.sql("""
                        insert into governance.gate
                            (id, work_item_id, stage, run_id, requester, tier, required_roles, subject, change_digest,
                             evidence, opened_at, status)
                        values (?, ?, 'test', ?, 'ann', 2, 'code-owner', ?, 'digest', '{}', now(), ?)""")
                .params(UUID.randomUUID(), workItem.value(), UUID.randomUUID(), subject, status)
                .update();
    }

    private WorkItemId changeSet(String status, Integer number, Boolean peopleCommitted) {
        var workItem = work();
        jdbc.sql("""
                        insert into change_delivery.change_set
                            (work_item_id, run_id, repository, branch, number, url, status, created_at, people_committed)
                        values (?, ?, 'pr', 'asf/x', ?, ?, ?, now(), ?)""")
                .params(
                        workItem.value(), UUID.randomUUID(), number,
                        number == null ? null : "https://example.test/" + number, status, peopleCommitted)
                .update();
        return workItem;
    }

    private void feedback(WorkItemId workItem, int position, String kinds) {
        jdbc.sql("""
                        insert into change_delivery.feedback
                            (work_item_id, position, feedback_id, kinds, returned_at, text, counts_as_round)
                        values (?, ?, ?, ?, now(), 'text', false)""")
                .params(workItem.value(), position, UUID.randomUUID(), kinds)
                .update();
    }
}
