package dev.asf.quality.persistence.suiteversion;

import dev.asf.quality.core.domain.port.SuiteVersions;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The published suite versions, in the table {@code suite_version}. */
@Repository
public class SuiteVersionsJdbc implements SuiteVersions {

    private final JdbcClient jdbc;

    SuiteVersionsJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> hash(String role, String suite, String version) {
        return jdbc.sql("select hash from quality.suite_version where role = ? and suite = ? and version = ?")
                .params(role, suite, version)
                .query(String.class)
                .optional();
    }

    @Override
    public void add(String role, String suite, String version, String hash) {
        jdbc.sql("""
                insert into quality.suite_version (role, suite, version, hash) values (?, ?, ?, ?)
                on conflict (role, suite, version) do nothing""")
                .params(role, suite, version, hash)
                .update();
    }
}
