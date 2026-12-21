package dev.asf.quality.persistence.sandboxremoval;

import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.RunId;
import dev.asf.quality.core.domain.port.SandboxRemovals;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SandboxRemovalsJdbc implements SandboxRemovals {

    private final JdbcClient jdbc;

    SandboxRemovalsJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(SandboxId id) {
        jdbc.sql("""
                insert into quality.sandbox_removal (run_id, attempt, due_at)
                values (?, ?, now() + interval '30 seconds')
                on conflict (run_id, attempt) do nothing""")
                .params(id.runId().value(), id.attempt())
                .update();
    }

    /** One statement, so that two callers take different rows. */
    @Override
    public List<SandboxId> takeDue() {
        return jdbc.sql("""
                update quality.sandbox_removal set due_at = now() + interval '30 seconds'
                where (run_id, attempt) in (
                    select run_id, attempt from quality.sandbox_removal
                    where due_at <= now() order by due_at limit 20 for update skip locked)
                returning run_id, attempt""")
                .query((row, _) -> new SandboxId(new RunId(row.getObject("run_id", UUID.class)), row.getInt("attempt")))
                .list();
    }

    @Override
    public void removed(SandboxId id) {
        jdbc.sql("delete from quality.sandbox_removal where run_id = ? and attempt = ?")
                .params(id.runId().value(), id.attempt())
                .update();
    }
}
