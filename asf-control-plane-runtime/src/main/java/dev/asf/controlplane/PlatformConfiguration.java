package dev.asf.controlplane;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.platform.messaging.FailedEvents;
import dev.asf.platform.messaging.Outbox;
import dev.asf.platform.messaging.OutboxCleanup;
import dev.asf.platform.messaging.OutboxListener;
import dev.asf.platform.messaging.OutboxRelay;
import dev.asf.platform.messaging.RetryPolicy;
import dev.asf.platform.messaging.Subscription;
import dev.asf.platform.observability.FactoryMetrics;
import dev.asf.workmanagement.core.application.countworkitems.CountWorkItemsQuery;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EntityScan("dev.asf")
@EnableJpaRepositories("dev.asf")
class PlatformConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    Outbox outbox(JdbcClient jdbc, JsonMapper json, ObjectProvider<OutboxListener> listeners) {
        // Asked at each commit: a listener reaches the outbox again, through the buses.
        return new Outbox(jdbc, json, () -> listeners.orderedStream().toList());
    }

    /** Counts what happens. {@code asf-platform-observability} says which metric follows from which event. */
    @Bean
    FactoryMetrics factoryMetrics(MeterRegistry meters, @Lazy RunCosts costs, @Lazy QueryBus queries, Clock clock) {
        Supplier<Map<dev.asf.workmanagement.api.WorkItemStatus, Long>> statuses = () -> {
            DomainQueryResponse<Map<WorkItemStatus, Long>> counts = queries.push(new CountWorkItemsQuery());
            return counts.getResponse().entrySet().stream()
                    .collect(Collectors.toMap(
                            count -> dev.asf.workmanagement.api.WorkItemStatus.valueOf(count.getKey().name()),
                            Map.Entry::getValue));
        };
        var costLookups = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("cost-metrics").factory());
        return new FactoryMetrics(meters, costs, statuses, costLookups, clock);
    }

    @Bean
    OutboxRelay outboxRelay(
            JdbcClient jdbc,
            TransactionTemplate tx,
            JsonMapper json,
            List<Subscription<?>> subscriptions,
            @Value("${asf.outbox.max-attempts}") int maxAttempts,
            @Value("${asf.outbox.retry-delay}") Duration retryDelay,
            @Value("${asf.outbox.max-retry-delay}") Duration maxRetryDelay) {
        return new OutboxRelay(
                jdbc, tx, json, subscriptions, new RetryPolicy(maxAttempts, retryDelay, maxRetryDelay));
    }

    @Bean
    FailedEvents failedEvents(JdbcClient jdbc, JsonMapper json) {
        return new FailedEvents(jdbc, json);
    }

    @Bean
    OutboxCleanup outboxCleanup(
            JdbcClient jdbc, TransactionTemplate tx, @Value("${asf.outbox.retention}") Duration retention) {
        return new OutboxCleanup(jdbc, tx, retention);
    }

    /** Each project owns a schema and its own migration history, so versions never collide. */
    @Bean
    FlywayMigrationStrategy migratePerSchema() {
        return flyway -> List.of("platform", "project_workflow", "work_management", "agent_execution", "knowledge", "governance",
                        "change_delivery")
                .forEach(schema -> Flyway.configure()
                .configuration(flyway.getConfiguration())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration/" + schema)
                .load()
                .migrate());
    }

    @Component
    static class RelaySchedule {

        private final OutboxRelay relay;

        RelaySchedule(OutboxRelay relay) {
            this.relay = relay;
        }

        @Scheduled(fixedDelayString = "${asf.outbox.poll-interval}")
        void poll() {
            relay.deliverPending();
        }
    }

    @Component
    static class CleanupSchedule {

        private final OutboxCleanup cleanup;

        CleanupSchedule(OutboxCleanup cleanup, @Value("${asf.outbox.cleanup-interval}") Duration interval) {
            if (!interval.isPositive()) {
                throw new IllegalArgumentException("asf.outbox.cleanup-interval must be above zero: " + interval);
            }
            this.cleanup = cleanup;
        }

        // At a fixed rate, it runs on a thread of its own, so a large backlog does not stop the relay.
        @Scheduled(fixedRateString = "${asf.outbox.cleanup-interval}")
        void remove() {
            cleanup.removeExpired();
        }
    }
}
