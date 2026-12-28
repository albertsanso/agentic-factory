package dev.asf.changedelivery.persistence.watchedbranch;

import dev.asf.changedelivery.api.BaseBranchBroken;
import dev.asf.changedelivery.core.domain.event.BaseBranchBrokenEvent;
import dev.asf.changedelivery.core.domain.model.WatchedBranch;
import dev.asf.changedelivery.core.domain.port.WatchedBranchRepository;
import dev.asf.platform.messaging.Outbox;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class WatchedBranchRepositoryJdbc implements WatchedBranchRepository {

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final DataSource dataSource;

    WatchedBranchRepositoryJdbc(JdbcClient jdbc, Outbox outbox, DataSource dataSource) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.dataSource = dataSource;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<WatchedBranch> find(String repository) {
        return jdbc.sql("select * from change_delivery.watched_branch where repository = ?")
                .param(repository)
                .query((row, _) -> {
                    var since = row.getTimestamp("since");
                    return WatchedBranch.createExisting(
                            row.getString("repository"), row.getString("branch"), row.getString("commit_id"),
                            since == null ? null : since.toInstant(), row.getString("last_passed"),
                            row.getString("broken_since"));
                })
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void save(WatchedBranch branch) {
        jdbc.sql("""
                        insert into change_delivery.watched_branch
                            (repository, branch, commit_id, since, last_passed, broken_since)
                        values (?, ?, ?, ?, ?, ?)
                        on conflict (repository) do update set
                            branch = excluded.branch, commit_id = excluded.commit_id, since = excluded.since,
                            last_passed = excluded.last_passed, broken_since = excluded.broken_since""")
                .params(
                        branch.repository(), branch.branch(), branch.commit(),
                        branch.since() == null ? null : Timestamp.from(branch.since()), branch.lastPassed(),
                        branch.brokenSince())
                .update();
        branch.getEvents().forEach(event -> {
            var broken = (BaseBranchBrokenEvent) event;
            outbox.append(new BaseBranchBroken(
                    broken.repository(), broken.branch(), broken.commit(), broken.lastPassed()));
        });
    }

    /** A session lock on a connection of its own, so that the action opens its transactions as usual. */
    @Override
    public void exclusively(String repository, Runnable action) {
        try (var connection = dataSource.getConnection();
                var lock = connection.prepareStatement("select pg_advisory_lock(hashtextextended(?, 42))");
                var unlock = connection.prepareStatement("select pg_advisory_unlock(hashtextextended(?, 42))")) {
            lock.setString(1, repository);
            lock.execute();
            try {
                action.run();
            } finally {
                unlock.setString(1, repository);
                unlock.execute();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("The watched branch of " + repository + " cannot be locked", e);
        }
    }
}
