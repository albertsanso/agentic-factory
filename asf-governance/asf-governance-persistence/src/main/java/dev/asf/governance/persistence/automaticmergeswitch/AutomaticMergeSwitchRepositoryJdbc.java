package dev.asf.governance.persistence.automaticmergeswitch;

import dev.asf.governance.api.AutomaticMergingResumed;
import dev.asf.governance.api.AutomaticMergingStopped;
import dev.asf.governance.core.domain.event.AutomaticMergingResumedEvent;
import dev.asf.governance.core.domain.event.AutomaticMergingStoppedEvent;
import dev.asf.governance.core.domain.model.AutomaticMergeSwitch;
import dev.asf.governance.core.domain.port.AutomaticMergeSwitchRepository;
import dev.asf.platform.messaging.Outbox;
import java.sql.Timestamp;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@code governance.automatic_merge_switch}. Plain JDBC: rows are only inserted and read. */
@Repository
public class AutomaticMergeSwitchRepositoryJdbc implements AutomaticMergeSwitchRepository {

    private final JdbcClient jdbc;
    private final Outbox outbox;

    AutomaticMergeSwitchRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    public Optional<AutomaticMergeSwitch> latest() {
        return jdbc.sql("""
                        select sequence, stopped, actor, switched_at, reason
                        from governance.automatic_merge_switch order by sequence desc limit 1""")
                .query((row, _) -> AutomaticMergeSwitch.createExisting(
                        row.getInt("sequence"),
                        row.getBoolean("stopped"),
                        row.getString("actor"),
                        row.getTimestamp("switched_at").toInstant(),
                        row.getString("reason")))
                .optional();
    }

    @Override
    @Transactional
    public boolean add(AutomaticMergeSwitch change) {
        var added = jdbc.sql("""
                        insert into governance.automatic_merge_switch (sequence, stopped, actor, switched_at, reason)
                        values (?, ?, ?, ?, ?)
                        on conflict (sequence) do nothing""")
                .params(
                        change.sequence(),
                        change.stopped(),
                        change.actor(),
                        Timestamp.from(change.switchedAt()),
                        change.reason())
                .update();
        if (added == 0) {
            return false;
        }
        for (var event : change.getEvents()) {
            outbox.append(switch (event) {
                case AutomaticMergingStoppedEvent stopped -> new AutomaticMergingStopped(stopped.actor());
                case AutomaticMergingResumedEvent resumed -> new AutomaticMergingResumed(resumed.actor());
                default -> throw new IllegalStateException("No published form of " + event.getClass());
            });
        }
        return true;
    }
}
