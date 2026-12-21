package dev.asf.quality.persistence.coveragebaseline;

import dev.asf.quality.core.domain.model.LineCount;
import dev.asf.quality.core.domain.port.CoverageBaselines;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CoverageBaselinesJdbc implements CoverageBaselines {

    private final JdbcClient jdbc;

    CoverageBaselinesJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LineCount> find(String repository, String commit, String command) {
        return jdbc.sql("""
                select covered, total from quality.coverage_baseline
                where repository = ? and commit_id = ? and command = ?""")
                .params(repository, commit, command)
                .query((row, _) -> new LineCount(row.getLong("covered"), row.getLong("total")))
                .optional();
    }

    @Override
    public void save(String repository, String commit, String command, LineCount total) {
        jdbc.sql("""
                insert into quality.coverage_baseline (repository, commit_id, command, covered, total)
                values (?, ?, ?, ?, ?)
                on conflict (repository, commit_id, command) do nothing""")
                .params(repository, commit, command, total.covered(), total.total())
                .update();
    }
}
