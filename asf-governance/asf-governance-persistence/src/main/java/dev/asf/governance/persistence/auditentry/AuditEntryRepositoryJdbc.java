package dev.asf.governance.persistence.auditentry;

import dev.asf.governance.core.JournalTypes;
import dev.asf.governance.core.WorkEnd;
import dev.asf.governance.core.domain.model.ActorSource;
import dev.asf.governance.core.domain.model.AuditEntry;
import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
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

    @Override
    public List<WorkEnd> workEnded(Instant from, Instant until) {
        return jdbc.sql("""
                        select work_item_id, recorded_at, type from governance.audit_entry
                        where type in (?, ?) and recorded_at >= ? and recorded_at < ?
                        order by recorded_at, seq""")
                .params(JournalTypes.DONE, JournalTypes.CANCELLED, Timestamp.from(from), Timestamp.from(until))
                .query((rs, _) -> end(rs))
                .list();
    }

    private static WorkEnd end(ResultSet rs) throws SQLException {
        return new WorkEnd(
                new WorkItemId(rs.getObject("work_item_id", UUID.class)),
                rs.getTimestamp("recorded_at").toInstant(),
                rs.getString("type").equals(JournalTypes.DONE));
    }

    /** The IDs are one array, as a statement takes only so many parameters. The first end counts, if there were two. */
    @Override
    public List<WorkEnd> workEnded(Collection<WorkItemId> workItemIds) {
        return jdbc.sql("""
                        select distinct on (work_item_id) work_item_id, recorded_at, type from governance.audit_entry
                        where work_item_id = any(?) and type in (?, ?)
                        order by work_item_id, recorded_at, seq""")
                .params(ids(workItemIds), JournalTypes.DONE, JournalTypes.CANCELLED)
                .query((rs, _) -> end(rs))
                .list();
    }

    @Override
    public Map<WorkItemId, Integer> reworkRounds(Collection<WorkItemId> workItemIds) {
        var rounds = new HashMap<WorkItemId, Integer>();
        jdbc.sql("""
                        select work_item_id, count(*) as rounds from governance.audit_entry
                        where work_item_id = any(?) and type = ?
                        group by work_item_id""")
                .params(ids(workItemIds), JournalTypes.REWORK_ROUND)
                .query((RowCallbackHandler) rs -> rounds.put(
                        new WorkItemId(rs.getObject("work_item_id", UUID.class)), rs.getInt("rounds")));
        return rounds;
    }

    private static UUID[] ids(Collection<WorkItemId> workItemIds) {
        return workItemIds.stream().map(WorkItemId::value).toArray(UUID[]::new);
    }

    /** The IDs are one array, as a statement takes only so many parameters. */
    @Override
    public Map<WorkItemId, Instant> lastBlocked(Collection<WorkItemId> workItemIds) {
        var times = new HashMap<WorkItemId, Instant>();
        jdbc.sql("""
                        select work_item_id, max(recorded_at) as blocked_at from governance.audit_entry
                        where work_item_id = any(?) and type = ?
                        group by work_item_id""")
                .params(ids(workItemIds), JournalTypes.BLOCKED)
                .query((RowCallbackHandler) rs -> times.put(
                        new WorkItemId(rs.getObject("work_item_id", UUID.class)),
                        rs.getTimestamp("blocked_at").toInstant()));
        return times;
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
