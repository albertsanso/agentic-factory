package dev.asf.governance.persistence.auditentry;

import dev.asf.governance.core.domain.model.ActorSource;
import dev.asf.governance.core.domain.model.AuditEntry;
import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The journal in {@code governance.audit_entry}. Plain JDBC: rows are inserted and read, never loaded to change. */
@Repository
public class AuditEntryRepositoryJdbc implements AuditEntryRepository {

    private static final String COLUMNS =
            "seq, event_id, recorded_at, type, work_item_id, run_id, actor, actor_source, detail";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    AuditEntryRepositoryJdbc(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Inside the transaction of what it records: without one, the entry could outlive an action that failed. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean append(AuditEntry entry) {
        return jdbc.sql("""
                        insert into governance.audit_entry
                            (event_id, recorded_at, type, work_item_id, run_id, actor, actor_source, detail)
                        values (?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (event_id) do nothing""")
                        .params(
                                entry.eventId(),
                                java.sql.Timestamp.from(entry.recordedAt()),
                                entry.type(),
                                entry.workItemId() == null ? null : entry.workItemId().value(),
                                entry.runId() == null ? null : entry.runId().value(),
                                entry.actor(),
                                entry.actorSource() == null ? null : entry.actorSource().name(),
                                json.writeValueAsString(entry.detail()))
                        .update()
                > 0;
    }

    @Override
    public List<StoredAuditEntry> read(WorkItemId workItemId, Long afterSeq, int limit) {
        var after = afterSeq == null ? 0L : afterSeq;
        var query = workItemId == null
                ? jdbc.sql("select " + COLUMNS + " from governance.audit_entry where seq > ? order by seq limit ?")
                        .params(after, limit)
                : jdbc.sql("select " + COLUMNS
                                + " from governance.audit_entry where work_item_id = ? and seq > ? order by seq limit ?")
                        .params(workItemId.value(), after, limit);
        return query.query(this::stored).list();
    }

    @Override
    public List<StoredAuditEntry> ofWorkItem(WorkItemId workItemId) {
        return jdbc.sql("select " + COLUMNS + " from governance.audit_entry where work_item_id = ? order by seq")
                .param(workItemId.value())
                .query(this::stored)
                .list();
    }

    @Override
    public Optional<StoredAuditEntry> findByEventId(UUID eventId) {
        return jdbc.sql("select " + COLUMNS + " from governance.audit_entry where event_id = ?")
                .param(eventId)
                .query(this::stored)
                .optional();
    }

    private StoredAuditEntry stored(ResultSet rs, int row) throws SQLException {
        var workItem = rs.getObject("work_item_id", UUID.class);
        var run = rs.getObject("run_id", UUID.class);
        var source = rs.getString("actor_source");
        return new StoredAuditEntry(
                rs.getLong("seq"),
                AuditEntry.record(
                        rs.getObject("event_id", UUID.class),
                        rs.getTimestamp("recorded_at").toInstant(),
                        rs.getString("type"),
                        workItem == null ? null : new WorkItemId(workItem),
                        run == null ? null : new RunId(run),
                        rs.getString("actor"),
                        source == null ? null : ActorSource.valueOf(source),
                        json.readValue(rs.getString("detail"), new TypeReference<Map<String, String>>() {})));
    }
}
