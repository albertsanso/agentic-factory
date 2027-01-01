package dev.asf.channels.persistence.notice;

import dev.asf.channels.core.domain.model.BudgetSpent;
import dev.asf.channels.core.domain.model.ChatRef;
import dev.asf.channels.core.domain.model.Message;
import dev.asf.channels.core.domain.model.Notice;
import dev.asf.channels.core.domain.port.NoticeRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class NoticeRepositoryJpa implements NoticeRepository {

    private final NoticeRepositoryHelper notices;
    private final JdbcClient jdbc;

    NoticeRepositoryJpa(NoticeRepositoryHelper notices, JdbcClient jdbc) {
        this.notices = notices;
        this.jdbc = jdbc;
    }

    /** One lock for each subject, so that two events at once make one notice. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Notice notice, UUID eventId) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(?, 0))")
                .param("channels:" + notice.subject())
                .query()
                .singleRow();
        var recorded = jdbc.sql("select count(*) from channels.notice_event where event_id = ?")
                .param(eventId)
                .query(Long.class)
                .single();
        if (recorded > 0) {
            return;
        }
        var existing = jdbc.sql("select id from channels.notice where subject = ?"
                        + (notice.onlyOnce() ? "" : " and not ended"))
                .param(notice.subject())
                .query(UUID.class)
                .optional();
        if (existing.isPresent()) {
            change(existing.get(), found -> found.join(notice));
        } else {
            insert(notice);
        }
        jdbc.sql("insert into channels.notice_event (event_id, notice_id) values (?, ?)")
                .params(eventId, existing.orElse(notice.id()))
                .update();
    }

    private void insert(Notice notice) {
        var budget = notice.budget();
        jdbc.sql("""
                        insert into channels.notice
                            (id, kind, subject, work_item_id, gate_id, result, pull_request_url, budget_scope,
                             budget_usd, cost_usd, created_at, seen_blocked, ended, settled, next_check_at, commit_id, author,
                             release_project, release_number, check_id)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, false, false, false, ?, ?, ?, ?, ?, ?)""")
                .params(
                        notice.id(), notice.kind().name(), notice.subject(),
                        notice.workItemId() == null ? null : notice.workItemId().value(),
                        notice.gateId(), notice.result() == null ? null : notice.result().name(),
                        notice.pullRequestUrl(), budget == null ? null : budget.scope().name(),
                        budget == null ? null : budget.budgetUsd(), budget == null ? null : budget.costUsd(),
                        Timestamp.from(notice.createdAt()), Timestamp.from(notice.createdAt()), notice.commit(),
                        notice.author(), notice.project(), notice.release(), notice.check())
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<Notice> find(UUID id) {
        return notices.findById(id).map(NoticeRepositoryJpa::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void update(UUID id, Consumer<Notice> change) {
        change(id, change);
    }

    private void change(UUID id, Consumer<Notice> change) {
        notices.findByIdForUpdate(id).ifPresent(row -> {
            var notice = toDomain(row);
            change.accept(notice);
            var budget = notice.budget();
            if (budget != null) {
                row.budgetScope = budget.scope();
                row.budgetUsd = budget.budgetUsd();
                row.costUsd = budget.costUsd();
            }
            row.seenBlocked = notice.seenBlocked();
            row.remindedAt = notice.remindedAt();
            row.escalatedAt = notice.escalatedAt();
            row.ended = notice.ended();
            row.settled = notice.settled();
            var messages = notice.messages().stream().map(NoticeRepositoryJpa::toRow).toList();
            row.messages.clear();
            row.messages.addAll(messages);
            // Written now: what follows in the transaction may be plain SQL.
            notices.flush();
        });
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<UUID> claim(Instant now, Duration lease) {
        return jdbc.sql("""
                        update channels.notice set claimed_until = ?
                        where id = (
                            select n.id from channels.notice n
                            where not n.settled and n.next_check_at <= ?
                              and (n.claimed_until is null or n.claimed_until < ?)
                            order by n.next_check_at
                            limit 1
                            for update skip locked)
                        returning id""")
                .params(Timestamp.from(now.plus(lease)), Timestamp.from(now), Timestamp.from(now))
                .query(UUID.class)
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void renew(UUID id, Instant until) {
        jdbc.sql("update channels.notice set claimed_until = ? where id = ? and claimed_until is not null")
                .params(Timestamp.from(until), id)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void release(UUID id, Instant next) {
        jdbc.sql("update channels.notice set claimed_until = null, next_check_at = ? where id = ?")
                .params(Timestamp.from(next), id)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void wake(UUID gateId, Instant now) {
        jdbc.sql("update channels.notice set next_check_at = ? where gate_id = ? and not settled")
                .params(Timestamp.from(now), gateId)
                .update();
    }

    private static Notice toDomain(NoticeJPA row) {
        return Notice.createExisting(
                row.id,
                row.kind,
                row.workItemId == null ? null : new WorkItemId(row.workItemId),
                row.gateId,
                row.result,
                row.pullRequestUrl,
                row.budgetScope == null ? null : new BudgetSpent(row.budgetScope, row.budgetUsd, row.costUsd),
                row.createdAt,
                row.seenBlocked,
                row.remindedAt,
                row.escalatedAt,
                row.ended,
                row.settled,
                row.messages.stream()
                        .map(m -> new Message(
                                m.user, m.kind, m.state, m.channel == null ? null : new ChatRef(m.channel, m.messageId),
                                m.shown, m.createdAt, m.sentAt, m.attempts, m.notBefore))
                        .toList())
                .about(row.commit, row.author)
                .of(row.releaseProject, row.releaseNumber)
                .of(row.checkId);
    }

    private static MessageJPA toRow(Message message) {
        var row = new MessageJPA();
        row.user = message.user();
        row.kind = message.kind();
        row.state = message.state();
        row.channel = message.ref() == null ? null : message.ref().channel();
        row.messageId = message.ref() == null ? null : message.ref().id();
        row.shown = message.shown();
        row.createdAt = message.createdAt();
        row.sentAt = message.sentAt();
        row.attempts = message.attempts();
        row.notBefore = message.notBefore();
        return row;
    }
}
