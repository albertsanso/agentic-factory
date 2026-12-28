package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.channels.core.domain.model.BudgetSpent;
import dev.asf.channels.core.domain.model.ChatRef;
import dev.asf.channels.core.domain.model.MessageKind;
import dev.asf.channels.core.domain.model.MessageState;
import dev.asf.channels.core.domain.model.Notice;
import dev.asf.channels.core.domain.model.NoticeKind;
import dev.asf.channels.core.domain.model.WorkResult;
import dev.asf.channels.core.domain.port.NoticeRepository;
import dev.asf.governance.api.BudgetScope;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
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

/** What the database promises about the notices of channels. */
@SpringBootTest(properties = {
    "asf.outbox.poll-interval=PT1H",
    "asf.agents-dir=../config/agents",
    "asf.policies-dir=../config/policies",
    "asf.quality-file=../config/quality.yaml"
})
class ChannelsPersistenceTest {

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
    private NoticeRepository notices;

    @Autowired
    private JdbcClient jdbc;

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    private final WorkItemId work = new WorkItemId(UUID.randomUUID());

    @BeforeEach
    void empty() {
        jdbc.sql("truncate channels.message, channels.notice_event, channels.notice").update();
    }

    @Test
    void aRepeatedEventMakesNoSecondNotice() {
        var event = UUID.randomUUID();
        notices.record(Notice.blocked(work, now), event);
        notices.record(Notice.blocked(work, now), event);

        assertThat(count()).isEqualTo(1);
    }

    @Test
    void aWorkItemHasOneRunningNoticeOfAKindAndAGateAndAResultOneForGood() {
        var first = Notice.budget(work, spent(BudgetScope.RUN, "6"), now);
        notices.record(first, UUID.randomUUID());
        notices.record(Notice.budget(work, spent(BudgetScope.WORK_ITEM, "40"), now), UUID.randomUUID());
        assertThat(count()).isEqualTo(1);
        assertThat(notices.find(first.id()).orElseThrow().budget().scope()).isEqualTo(BudgetScope.WORK_ITEM);

        notices.update(first.id(), Notice::end);
        notices.record(Notice.budget(work, spent(BudgetScope.RUN, "6"), now), UUID.randomUUID());
        assertThat(count()).isEqualTo(2);

        var result = Notice.result(work, WorkResult.DONE, null, now);
        notices.record(result, UUID.randomUUID());
        notices.update(result.id(), Notice::end);
        notices.record(Notice.result(work, WorkResult.DONE, null, now), UUID.randomUUID());
        var gate = UUID.randomUUID();
        var gated = Notice.gate(work, gate, now);
        notices.record(gated, UUID.randomUUID());
        notices.update(gated.id(), Notice::end);
        notices.record(Notice.gate(work, gate, now), UUID.randomUUID());
        assertThat(count()).isEqualTo(4);
    }

    @Test
    void twoEventsAtOnceForOneWorkItemMakeOneNotice() throws Exception {
        var barrier = new CyclicBarrier(8);
        try (var threads = Executors.newFixedThreadPool(8)) {
            Callable<Void> record = () -> {
                barrier.await();
                notices.record(Notice.blocked(work, now), UUID.randomUUID());
                return null;
            };
            for (var done : threads.invokeAll(java.util.Collections.nCopies(8, record))) {
                done.get();
            }
        }

        assertThat(count()).isEqualTo(1);
        assertThat(jdbc.sql("select count(*) from channels.notice_event").query(Long.class).single()).isEqualTo(8);
    }

    @Test
    void keepsWhatHappenedToTheMessages() {
        var notice = Notice.gate(work, UUID.randomUUID(), now);
        notices.record(notice, UUID.randomUUID());
        notices.update(notice.id(), found -> {
            found.plan("cora", MessageKind.FIRST, now);
            found.plan("sam", MessageKind.FIRST, now);
            found.remind(now);
        });
        notices.update(notice.id(), found -> {
            found.sent("cora", MessageKind.FIRST, new ChatRef("D1", "1.2"), "shown", now);
            found.retryLater("sam", MessageKind.FIRST, now.plusSeconds(30));
        });

        var stored = notices.find(notice.id()).orElseThrow();
        assertThat(stored.kind()).isEqualTo(NoticeKind.GATE);
        assertThat(stored.remindedAt()).isEqualTo(now);
        var sent = stored.message("cora", MessageKind.FIRST).orElseThrow();
        assertThat(sent.state()).isEqualTo(MessageState.SENT);
        assertThat(sent.ref()).isEqualTo(new ChatRef("D1", "1.2"));
        assertThat(sent.sentAt()).isEqualTo(now);
        var waiting = stored.message("sam", MessageKind.FIRST).orElseThrow();
        assertThat(waiting.attempts()).isEqualTo(1);
        assertThat(waiting.notBefore()).isEqualTo(now.plusSeconds(30));

        notices.update(notice.id(), found -> found.drop("sam", MessageKind.FIRST));
        assertThat(notices.find(notice.id()).orElseThrow().messages()).hasSize(1);
    }

    @Test
    void aClaimedNoticeIsNobodyElsesUntilTheLeaseIsOver() {
        var notice = Notice.blocked(work, now);
        notices.record(notice, UUID.randomUUID());
        var lease = Duration.ofSeconds(60);

        assertThat(notices.claim(now, lease)).contains(notice.id());
        assertThat(notices.claim(now.plusSeconds(59), lease)).isEmpty();
        notices.renew(notice.id(), now.plusSeconds(120));
        assertThat(notices.claim(now.plusSeconds(119), lease)).isEmpty();
        assertThat(notices.claim(now.plusSeconds(121), lease)).contains(notice.id());

        notices.release(notice.id(), now.plusSeconds(130));
        assertThat(notices.claim(now.plusSeconds(129), lease)).isEmpty();
        assertThat(notices.claim(now.plusSeconds(130), lease)).contains(notice.id());

        notices.update(notice.id(), found -> {
            found.end();
            found.settle();
        });
        notices.release(notice.id(), now);
        assertThat(notices.claim(now.plusSeconds(1000), lease)).isEmpty();
    }

    @Test
    void aWokenGateIsLookedAtNow() {
        var gate = UUID.randomUUID();
        var notice = Notice.gate(work, gate, now);
        notices.record(notice, UUID.randomUUID());
        notices.release(notice.id(), now.plusSeconds(3600));
        assertThat(notices.claim(now, Duration.ofSeconds(60))).isEmpty();

        notices.wake(gate, now);

        assertThat(notices.claim(now, Duration.ofSeconds(60))).contains(notice.id());
    }

    private long count() {
        return jdbc.sql("select count(*) from channels.notice").query(Long.class).single();
    }

    private static BudgetSpent spent(BudgetScope scope, String budget) {
        return new BudgetSpent(scope, new BigDecimal(budget), new BigDecimal("7.5"));
    }
}
