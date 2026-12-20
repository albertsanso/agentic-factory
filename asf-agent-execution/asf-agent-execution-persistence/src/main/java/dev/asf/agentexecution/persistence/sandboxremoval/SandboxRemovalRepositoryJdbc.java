package dev.asf.agentexecution.persistence.sandboxremoval;

import dev.asf.agentexecution.core.domain.model.PendingRemoval;
import dev.asf.agentexecution.core.domain.port.SandboxRemovalRepository;
import dev.asf.platform.kernel.RunId;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The sandboxes to remove, in the table {@code sandbox_removal}. Plain JDBC; times come from the database. */
@Repository
public class SandboxRemovalRepositoryJdbc implements SandboxRemovalRepository {

    /** How long a taken row waits before it is due again. */
    static final String RETRY_AFTER = "30 seconds";

    /** How long after its claim ended a sandbox is removed for the last time. */
    static final String LAST_REMOVAL_AFTER = "2 minutes";

    private final JdbcClient jdbc;

    public SandboxRemovalRepositoryJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Records a removal. Called in the transaction that ends the claim. */
    public static void record(JdbcClient jdbc, RunId runId, int attempt) {
        jdbc.sql("""
                        insert into agent_execution.sandbox_removal (run_id, attempt, due_at)
                        values (?, ?, now() + interval '%s')
                        on conflict (run_id, attempt) do nothing"""
                        .formatted(RETRY_AFTER))
                .param(runId.value())
                .param(attempt)
                .update();
    }

    @Override
    public Optional<PendingRemoval> takeDue() {
        // One statement: the lock is held only while the row is moved, never during the removal.
        return jdbc.sql("""
                        update agent_execution.sandbox_removal
                        set due_at = now() + interval '%s'
                        where (run_id, attempt) = (
                            select run_id, attempt from agent_execution.sandbox_removal
                            where due_at <= now()
                            order by due_at
                            limit 1
                            for update skip locked)
                        returning run_id, attempt"""
                        .formatted(RETRY_AFTER))
                .query((rs, _) -> new PendingRemoval(new RunId(rs.getObject("run_id", UUID.class)), rs.getInt("attempt")))
                .optional();
    }

    @Override
    public void removed(RunId runId, int attempt) {
        var deleted = jdbc.sql("""
                        delete from agent_execution.sandbox_removal
                        where run_id = ? and attempt = ? and recorded_at + interval '%s' <= now()"""
                        .formatted(LAST_REMOVAL_AFTER))
                .param(runId.value())
                .param(attempt)
                .update();
        if (deleted == 0) {
            jdbc.sql("""
                            update agent_execution.sandbox_removal
                            set due_at = recorded_at + interval '%s'
                            where run_id = ? and attempt = ?"""
                            .formatted(LAST_REMOVAL_AFTER))
                    .param(runId.value())
                    .param(attempt)
                    .update();
        }
    }
}
