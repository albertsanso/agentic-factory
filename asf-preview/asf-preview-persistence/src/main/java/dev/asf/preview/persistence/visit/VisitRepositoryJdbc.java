package dev.asf.preview.persistence.visit;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.domain.model.Visit;
import dev.asf.preview.core.domain.port.VisitRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Plain SQL: a visit is a row that is looked up at each request and nothing more. */
@Repository
public class VisitRepositoryJdbc implements VisitRepository {

    private final JdbcClient jdbc;

    VisitRepositoryJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void create(byte[] ticket, Visit visit, Instant expires) {
        // Sessions last days at most, so a visit this old opens nothing.
        jdbc.sql("delete from preview.visit where created_at < now() - interval '30 days'").update();
        jdbc.sql("""
                        insert into preview.visit
                            (ticket_sha256, work_item_id, user_name, session_sha256, ticket_expires)
                        values (?, ?, ?, ?, ?)""")
                .params(ticket, visit.workItemId().value(), visit.user(), visit.session(), Timestamp.from(expires))
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean enter(byte[] ticket, WorkItemId workItemId, byte[] cookie, Instant now) {
        return jdbc.sql("""
                        update preview.visit set cookie_sha256 = ?
                        where ticket_sha256 = ? and work_item_id = ? and cookie_sha256 is null and ticket_expires > ?""")
                .params(cookie, ticket, workItemId.value(), Timestamp.from(now))
                .update() == 1;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<Visit> find(byte[] cookie, WorkItemId workItemId) {
        return jdbc.sql("""
                        select work_item_id, user_name, session_sha256 from preview.visit
                        where cookie_sha256 = ? and work_item_id = ?""")
                .params(cookie, workItemId.value())
                .query((row, _) -> new Visit(
                        new WorkItemId(row.getObject("work_item_id", UUID.class)),
                        row.getString("user_name"),
                        row.getString("session_sha256")))
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean firstSight(byte[] cookie, int generation) {
        return jdbc.sql("""
                        update preview.visit set seen_generation = ? where cookie_sha256 = ? and seen_generation <> ?""")
                .params(generation, cookie, generation)
                .update() == 1;
    }
}
