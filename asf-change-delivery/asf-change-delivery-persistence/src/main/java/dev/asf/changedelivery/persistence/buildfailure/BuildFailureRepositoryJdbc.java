package dev.asf.changedelivery.persistence.buildfailure;

import dev.asf.changedelivery.api.BuildJudged;
import dev.asf.changedelivery.api.BuildRepeated;
import dev.asf.changedelivery.core.domain.event.BuildJudgedEvent;
import dev.asf.changedelivery.core.domain.event.BuildRepeatedEvent;
import dev.asf.changedelivery.core.domain.model.BuildFailure;
import dev.asf.changedelivery.core.domain.model.BuildState;
import dev.asf.changedelivery.core.domain.model.FailedCheck;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Plain JDBC: a failure is written once or twice, and read as a whole. */
@Repository
public class BuildFailureRepositoryJdbc implements BuildFailureRepository {

    private static final String SELECT =
            "select github, commit_id, state, repeated, found_at, judged_at from change_delivery.build_failure ";

    private final JdbcClient jdbc;
    private final Outbox outbox;

    BuildFailureRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<BuildFailure> find(String github, String commit) {
        return jdbc.sql(SELECT + "where github = ? and commit_id = ?")
                .params(github, commit)
                .query((row, _) -> failure(row))
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean insert(BuildFailure failure) {
        var inserted = jdbc.sql("""
                        insert into change_delivery.build_failure
                            (github, commit_id, state, repeated, found_at, judged_at)
                        values (?, ?, ?, ?, ?, ?)
                        on conflict do nothing""")
                .params(
                        failure.github(), failure.commit(), failure.state().name(), failure.repeated(),
                        Timestamp.from(failure.foundAt()), timestamp(failure.judgedAt()))
                .update();
        if (inserted == 0) {
            return false;
        }
        var checks = failure.checks();
        for (int position = 0; position < checks.size(); position++) {
            jdbc.sql("""
                            insert into change_delivery.build_failure_check (github, commit_id, position, name, url)
                            values (?, ?, ?, ?, ?)""")
                    .params(
                            failure.github(), failure.commit(), position, checks.get(position).name(),
                            checks.get(position).url())
                    .update();
        }
        publish(failure);
        return true;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean update(String github, String commit, Predicate<BuildFailure> change) {
        var found = jdbc.sql(SELECT + "where github = ? and commit_id = ? for update")
                .params(github, commit)
                .query((row, _) -> failure(row))
                .optional();
        if (found.isEmpty() || !change.test(found.get())) {
            return false;
        }
        var failure = found.get();
        jdbc.sql("""
                        update change_delivery.build_failure set state = ?, repeated = ?, judged_at = ?
                        where github = ? and commit_id = ?""")
                .params(failure.state().name(), failure.repeated(), timestamp(failure.judgedAt()), github, commit)
                .update();
        publish(failure);
        return true;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<BuildFailure> latest(String github, int limit) {
        return jdbc.sql(SELECT + "where github = ? order by found_at desc, commit_id limit ?")
                .params(github, limit)
                .query((row, _) -> failure(row))
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<BuildFailure> findByCommits(String github, Collection<String> commits) {
        if (commits.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(SELECT + "where github = :github and commit_id in (:commits) order by found_at desc")
                .param("github", github)
                .param("commits", commits)
                .query((row, _) -> failure(row))
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int removeFoundBefore(Instant cutoff) {
        return jdbc.sql("""
                        delete from change_delivery.build_failure f
                        where f.found_at < ?
                          and not exists (
                              select 1 from change_delivery.change_set c
                              where c.seen_head = f.commit_id and c.status in ('OPEN', 'REVISING', 'FAILED'))
                          and not exists (
                              select 1 from change_delivery.watched_branch w where w.commit_id = f.commit_id)""")
                .params(Timestamp.from(cutoff))
                .update();
    }

    private BuildFailure failure(ResultSet row) throws SQLException {
        var github = row.getString("github");
        var commit = row.getString("commit_id");
        var judged = row.getTimestamp("judged_at");
        var checks = jdbc.sql("""
                        select name, url from change_delivery.build_failure_check
                        where github = ? and commit_id = ? order by position""")
                .params(github, commit)
                .query((check, _) -> new FailedCheck(check.getString("name"), check.getString("url")))
                .list();
        return BuildFailure.createExisting(
                github,
                commit,
                checks,
                BuildState.valueOf(row.getString("state")),
                row.getBoolean("repeated"),
                row.getTimestamp("found_at").toInstant(),
                judged == null ? null : judged.toInstant());
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private void publish(BuildFailure failure) {
        failure.getEvents().stream().map(BuildFailureRepositoryJdbc::published).forEach(outbox::append);
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case BuildRepeatedEvent e -> new BuildRepeated(e.github(), e.commit(), e.checks());
            case BuildJudgedEvent e ->
                new BuildJudged(e.github(), e.commit(), e.state().name(), e.repeated(), e.checks());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
