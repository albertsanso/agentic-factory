package dev.asf.controlplane;

import dev.asf.platform.messaging.Outbox;
import dev.asf.platform.messaging.OutboxRelay;
import dev.asf.platform.messaging.Subscription;
import java.time.Clock;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
    Outbox outbox(JdbcClient jdbc, JsonMapper json) {
        return new Outbox(jdbc, json);
    }

    @Bean
    OutboxRelay outboxRelay(
            JdbcClient jdbc, TransactionTemplate tx, JsonMapper json, List<Subscription<?>> subscriptions) {
        return new OutboxRelay(jdbc, tx, json, subscriptions);
    }

    /** Each project owns a schema and its own migration history, so versions never collide. */
    @Bean
    FlywayMigrationStrategy migratePerSchema() {
        return flyway -> List.of("platform", "project_workflow", "work_management", "agent_execution", "governance")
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
}
