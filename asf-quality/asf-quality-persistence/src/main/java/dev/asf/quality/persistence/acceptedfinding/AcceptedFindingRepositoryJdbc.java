package dev.asf.quality.persistence.acceptedfinding;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import dev.asf.quality.api.FindingAccepted;
import dev.asf.quality.core.domain.event.FindingAcceptedEvent;
import dev.asf.quality.core.domain.model.AcceptedFinding;
import dev.asf.quality.core.domain.model.Acceptance;
import dev.asf.quality.core.domain.port.AcceptedFindingRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class AcceptedFindingRepositoryJdbc implements AcceptedFindingRepository {

    private final JdbcClient jdbc;
    private final Outbox outbox;

    AcceptedFindingRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void insertIfAbsent(AcceptedFinding accepted) {
        var inserted = jdbc.sql("""
                insert into quality.accepted_finding (work_item_id, fingerprint, actor, reason, accepted_at)
                values (?, ?, ?, ?, ?)
                on conflict (work_item_id, fingerprint) do nothing""")
                .params(
                        accepted.workItemId().value(),
                        accepted.fingerprint(),
                        accepted.acceptance().by(),
                        accepted.acceptance().reason(),
                        accepted.acceptance().at().atOffset(ZoneOffset.UTC))
                .update();
        if (inserted == 1) {
            accepted.getEvents().forEach(event -> {
                var e = (FindingAcceptedEvent) event;
                outbox.append(new FindingAccepted(e.workItemId(), e.fingerprint(), e.actor()));
            });
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<AcceptedFinding> findByWorkItem(WorkItemId workItemId) {
        return jdbc.sql("select * from quality.accepted_finding where work_item_id = ? order by accepted_at")
                .param(workItemId.value())
                .query((row, _) -> AcceptedFinding.createExisting(
                        workItemId,
                        row.getString("fingerprint"),
                        new Acceptance(
                                row.getString("actor"),
                                row.getString("reason"),
                                row.getObject("accepted_at", OffsetDateTime.class).toInstant())))
                .list();
    }
}
