package dev.asf.issuetracking.persistence.trackedissue;

import dev.asf.issuetracking.core.domain.model.CommentKind;
import dev.asf.issuetracking.core.domain.model.RefusalReason;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackedStatus;
import dev.asf.issuetracking.core.domain.model.TrackerAccount;
import dev.asf.issuetracking.core.domain.model.TrackerComment;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class TrackedIssueRepositoryJdbc implements TrackedIssueRepository {

    private static final String OPEN = "status in ('WAITING', 'STARTED')";

    private final JdbcClient jdbc;

    TrackedIssueRepositoryJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TrackedIssue> find(String label) {
        return jdbc.sql("select * from issue_tracking.tracked_issue where label = :label")
                .param("label", label)
                .query((row, _) -> read(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TrackedIssue> findOpen(String repository, int number) {
        return jdbc.sql("select * from issue_tracking.tracked_issue where repository = :repository "
                        + "and number = :number and " + OPEN)
                .param("repository", repository)
                .param("number", number)
                .query((row, _) -> read(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TrackedIssue> findOpen(String repository) {
        return jdbc.sql("select * from issue_tracking.tracked_issue where repository = :repository and " + OPEN
                        + " order by labelled_at, label")
                .param("repository", repository)
                .query((row, _) -> read(row))
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TrackedIssue> findUnfinished() {
        return jdbc.sql("select * from issue_tracking.tracked_issue where not finished order by labelled_at, label")
                .query((row, _) -> read(row))
                .list();
    }

    @Override
    @Transactional
    public boolean create(TrackedIssue issue) {
        var created = jdbc.sql("""
                        insert into issue_tracking.tracked_issue (label, repository, number, account_login, account_id,
                            labelled_at, user_name, status, refusal, queued, work_item_id, similar_work, silenced,
                            finished)
                        values (:label, :repository, :number, :login, :account, :labelledAt, :user, :status, :refusal,
                            :queued, :workItem, :similar, :silenced, :finished)
                        on conflict do nothing
                        """)
                .param("label", issue.label())
                .param("repository", issue.repository())
                .param("number", issue.number())
                .param("login", issue.account().login())
                .param("account", issue.account().id())
                .param("labelledAt", Timestamp.from(issue.labelledAt()))
                .param("user", issue.user())
                .param("status", issue.status().name())
                .param("refusal", name(issue.refusal()))
                .param("queued", issue.queued())
                .param("workItem", issue.workItem() == null ? null : issue.workItem().value())
                .param("similar", similar(issue))
                .param("silenced", issue.silenced())
                .param("finished", issue.finished())
                .update() == 1;
        if (created) {
            saveComments(issue);
        }
        return created;
    }

    @Override
    @Transactional
    public void update(String label, Consumer<TrackedIssue> change) {
        jdbc.sql("select * from issue_tracking.tracked_issue where label = :label for update")
                .param("label", label)
                .query((row, _) -> read(row))
                .optional()
                .ifPresent(issue -> {
                    change.accept(issue);
                    save(issue);
                });
    }

    @Override
    @Transactional
    public Instant firstLook(Look look, Instant now) {
        jdbc.sql("insert into issue_tracking.first_look (repository, label, looked_at) "
                        + "values (:repository, :label, :now) on conflict do nothing")
                .param("repository", look.repository())
                .param("label", look.label())
                .param("now", Timestamp.from(now))
                .update();
        return jdbc.sql("select looked_at from issue_tracking.first_look "
                        + "where repository = :repository and label = :label")
                .param("repository", look.repository())
                .param("label", look.label())
                .query((row, _) -> instant(row, "looked_at"))
                .single();
    }

    @Override
    @Transactional
    public void forgetFirstLooks(Collection<Look> configured) {
        var stored = jdbc.sql("select repository, label from issue_tracking.first_look")
                .query((row, _) -> new Look(row.getString("repository"), row.getString("label")))
                .list();
        for (var look : stored) {
            if (!configured.contains(look)) {
                jdbc.sql("delete from issue_tracking.first_look where repository = :repository and label = :label")
                        .param("repository", look.repository())
                        .param("label", look.label())
                        .update();
            }
        }
    }

    private void save(TrackedIssue issue) {
        jdbc.sql("""
                        update issue_tracking.tracked_issue set status = :status, refusal = :refusal, queued = :queued,
                            work_item_id = :workItem, similar_work = :similar, silenced = :silenced,
                            finished = :finished
                        where label = :label
                        """)
                .param("status", issue.status().name())
                .param("refusal", name(issue.refusal()))
                .param("queued", issue.queued())
                .param("workItem", issue.workItem() == null ? null : issue.workItem().value())
                .param("similar", similar(issue))
                .param("silenced", issue.silenced())
                .param("finished", issue.finished())
                .param("label", issue.label())
                .update();
        saveComments(issue);
    }

    /** The rows are those of the aggregate: a comment that was dropped goes. */
    private void saveComments(TrackedIssue issue) {
        jdbc.sql("delete from issue_tracking.tracker_comment where label = :label")
                .param("label", issue.label())
                .update();
        var position = 0;
        for (var comment : issue.comments()) {
            jdbc.sql("""
                            insert into issue_tracking.tracker_comment (id, label, position, kind, comment_key, quoted,
                                external_id, digest, ignored_up_to, edited, answered, failures, next_attempt)
                            values (:id, :label, :position, :kind, :key, :quoted, :external, :digest, :ignored,
                                :edited, :answered, :failures, :next)
                            """)
                    .param("id", comment.id())
                    .param("label", issue.label())
                    .param("position", position++)
                    .param("kind", comment.kind().name())
                    .param("key", comment.key())
                    .param("quoted", comment.quoted())
                    .param("external", comment.externalId())
                    .param("digest", comment.digest())
                    .param("ignored", comment.ignoredUpTo())
                    .param("edited", comment.edited())
                    .param("answered", comment.isAnswered())
                    .param("failures", comment.failures())
                    .param("next", comment.nextAttempt() == null ? null : Timestamp.from(comment.nextAttempt()))
                    .update();
        }
    }

    private TrackedIssue read(ResultSet row) throws SQLException {
        var label = row.getString("label");
        var comments = jdbc.sql("select * from issue_tracking.tracker_comment where label = :label order by position")
                .param("label", label)
                .query((comment, _) -> new TrackerComment(
                        comment.getObject("id", UUID.class),
                        CommentKind.valueOf(comment.getString("kind")),
                        comment.getString("comment_key"),
                        comment.getString("quoted"),
                        comment.getObject("external_id", Long.class),
                        comment.getString("digest"),
                        comment.getLong("ignored_up_to"),
                        comment.getBoolean("edited"),
                        comment.getBoolean("answered"),
                        comment.getInt("failures"),
                        instant(comment, "next_attempt")))
                .list();
        var workItem = row.getObject("work_item_id", UUID.class);
        var refusal = row.getString("refusal");
        return new TrackedIssue(
                label,
                row.getString("repository"),
                row.getInt("number"),
                new TrackerAccount(row.getString("account_login"), row.getLong("account_id")),
                instant(row, "labelled_at"),
                row.getString("user_name"),
                TrackedStatus.valueOf(row.getString("status")),
                refusal == null ? null : RefusalReason.valueOf(refusal),
                row.getBoolean("queued"),
                workItem == null ? null : new WorkItemId(workItem),
                Arrays.stream((UUID[]) row.getArray("similar_work").getArray()).map(WorkItemId::new).toList(),
                row.getBoolean("silenced"),
                row.getBoolean("finished"),
                comments);
    }

    private static UUID[] similar(TrackedIssue issue) {
        return issue.similar().stream().map(WorkItemId::value).toArray(UUID[]::new);
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
