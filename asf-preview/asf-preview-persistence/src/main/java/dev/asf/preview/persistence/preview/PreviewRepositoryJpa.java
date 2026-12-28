package dev.asf.preview.persistence.preview;

import dev.asf.execution.api.EgressRequest;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import dev.asf.preview.api.PreviewEnded;
import dev.asf.preview.api.PreviewStarted;
import dev.asf.preview.api.PreviewVersionShown;
import dev.asf.preview.core.domain.event.PreviewEndedEvent;
import dev.asf.preview.core.domain.event.PreviewStartedEvent;
import dev.asf.preview.core.domain.event.PreviewVersionShownEvent;
import dev.asf.preview.core.domain.model.Generation;
import dev.asf.preview.core.domain.model.Preview;
import dev.asf.preview.core.domain.model.PreviewVersion;
import dev.asf.preview.core.domain.port.PreviewRepository;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PreviewRepositoryJpa implements PreviewRepository {

    private final PreviewRepositoryHelper previews;
    private final Outbox outbox;
    private final JdbcClient jdbc;

    PreviewRepositoryJpa(PreviewRepositoryHelper previews, Outbox outbox, JdbcClient jdbc) {
        this.previews = previews;
        this.outbox = outbox;
        this.jdbc = jdbc;
    }

    /** One lock for all, so that the limit holds when several start at once; held for one insert. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Outcome insert(Preview preview, int limit) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended('preview:limit', 0))").query().singleRow();
        if (previews.findLiveId(preview.workItemId().value()).isPresent()) {
            return Outcome.EXISTS;
        }
        var live = jdbc.sql("select count(*) from preview.preview where state in ('STARTING', 'RUNNING')")
                .query(Long.class)
                .single();
        if (live >= limit) {
            return Outcome.LIMIT;
        }
        jdbc.sql("""
                        insert into preview.preview
                            (id, work_item_id, repository, started_by, started_at, ends_at, state, next_check_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(
                        preview.id(), preview.workItemId().value(), preview.repository(), preview.startedBy(),
                        Timestamp.from(preview.startedAt()), Timestamp.from(preview.endsAt()), preview.state().name(),
                        Timestamp.from(preview.startedAt()))
                .update();
        for (var generation : preview.generations()) {
            jdbc.sql("""
                            insert into preview.generation
                                (preview_id, number, digest, head, ready, removal, removed, output)
                            values (?, ?, ?, ?, false, false, false, null)""")
                    .params(preview.id(), generation.number(), generation.version().digest(), generation.version().head())
                    .update();
        }
        publish(preview);
        return Outcome.CREATED;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<Preview> find(UUID id) {
        return previews.findById(id).map(PreviewRepositoryJpa::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<Preview> findLive(WorkItemId workItemId) {
        return previews.findLiveId(workItemId.value()).flatMap(previews::findById).map(PreviewRepositoryJpa::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<Preview> findLatest(WorkItemId workItemId) {
        return previews.findLatestId(workItemId.value()).flatMap(previews::findById).map(PreviewRepositoryJpa::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean update(UUID id, Consumer<Preview> change) {
        var row = previews.findByIdForUpdate(id);
        if (row.isEmpty()) {
            return false;
        }
        var jpa = row.get();
        var preview = toDomain(jpa);
        change.accept(preview);
        jpa.state = preview.state();
        jpa.reason = preview.reason();
        var generations = preview.generations().stream().map(PreviewRepositoryJpa::toRow).toList();
        jpa.generations.clear();
        jpa.generations.addAll(generations);
        publish(preview);
        return true;
    }

    /** Also a preview that ended with a sandbox that is still to be removed has something to do. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<UUID> claim(Instant now, Duration lease) {
        return jdbc.sql("""
                        update preview.preview set claimed_until = ?
                        where id = (
                            select p.id from preview.preview p
                            where p.next_check_at <= ? and (p.claimed_until is null or p.claimed_until < ?)
                              and (p.state in ('STARTING', 'RUNNING')
                                   or exists (select 1 from preview.generation g
                                              where g.preview_id = p.id and g.removal and not g.removed))
                            order by p.next_check_at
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
        jdbc.sql("update preview.preview set claimed_until = ? where id = ?")
                .params(Timestamp.from(until), id)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void release(UUID id, Instant next) {
        jdbc.sql("update preview.preview set claimed_until = null, next_check_at = ? where id = ?")
                .params(Timestamp.from(next), id)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordEgress(UUID id, int generation, List<EgressRequest> requests) {
        for (var request : requests) {
            jdbc.sql("""
                            insert into preview.egress_request
                                (preview_id, generation, sequence, requested_at, host, port, decision, reason)
                            values (?, ?, ?, ?, ?, ?, ?, ?)
                            on conflict do nothing""")
                    .params(
                            id, generation, request.sequence(), Timestamp.from(request.time()), request.host(),
                            request.port(), request.decision(), request.reason())
                    .update();
        }
    }

    private void publish(Preview preview) {
        preview.getEvents().stream().map(PreviewRepositoryJpa::published).forEach(outbox::append);
    }

    private static DomainEvent published(Event event) {
        return switch (event) {
            case PreviewStartedEvent e -> new PreviewStarted(e.workItemId(), e.startedBy());
            case PreviewVersionShownEvent e -> new PreviewVersionShown(e.workItemId(), e.generation(), e.version());
            case PreviewEndedEvent e -> new PreviewEnded(e.workItemId(), e.reason(), e.stoppedBy());
            default -> throw new IllegalStateException("Unknown event " + event.getClass());
        };
    }

    private static GenerationJPA toRow(Generation generation) {
        var row = new GenerationJPA();
        row.number = generation.number();
        row.digest = generation.version().digest();
        row.head = generation.version().head();
        row.ready = generation.ready();
        row.removal = generation.removal();
        row.removed = generation.removed();
        row.output = generation.output();
        return row;
    }

    private static Preview toDomain(PreviewJPA jpa) {
        var generations = jpa.generations.stream()
                .map(g -> new Generation(
                        g.number, new PreviewVersion(g.digest, g.head), g.ready, g.removal, g.removed, g.output))
                .sorted(java.util.Comparator.comparingInt(Generation::number))
                .toList();
        return Preview.createExisting(
                jpa.id, new WorkItemId(jpa.workItemId), jpa.repository, jpa.startedBy, jpa.startedAt, jpa.endsAt,
                jpa.state, jpa.reason, generations);
    }
}
