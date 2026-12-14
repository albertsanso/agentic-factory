package dev.asf.platform.messaging;

import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** One PostgreSQL for the tests of this module, with an empty outbox for each of them. */
class OutboxDatabase {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    static {
        POSTGRES.start();
    }

    final DriverManagerDataSource dataSource = new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    final JdbcClient jdbc = JdbcClient.create(dataSource);
    final DataSourceTransactionManager transactions = new DataSourceTransactionManager(dataSource);
    final TransactionTemplate tx = new TransactionTemplate(transactions);

    /** Drops what is there and migrates the schema, up to the given version or to the latest one. */
    OutboxDatabase migrate(String target) {
        jdbc.sql("drop schema if exists platform cascade").update();
        Flyway.configure()
                .dataSource(dataSource)
                .schemas("platform")
                .defaultSchema("platform")
                .locations("classpath:db/migration/platform")
                .target(target)
                .load()
                .migrate();
        return this;
    }
}
