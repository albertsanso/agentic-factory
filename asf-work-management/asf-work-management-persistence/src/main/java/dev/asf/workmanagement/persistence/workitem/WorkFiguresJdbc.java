package dev.asf.workmanagement.persistence.workitem;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.BlockedWork;
import dev.asf.workmanagement.core.ChangeWork;
import dev.asf.workmanagement.core.OpenCount;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.WorkFigures;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Plain SQL. The IDs and the projects are one array each, as a statement takes only so many parameters. */
@Repository
public class WorkFiguresJdbc implements WorkFigures {

    /** The first line of the description, as in the list of work items. */
    private static final String TITLE =
            "split_part(ltrim(w.description, E' \\t\\r\\n'), E'\\n', 1) as title";

    private final JdbcClient jdbc;

    WorkFiguresJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Set<WorkItemId> following(String workflow, Collection<WorkItemId> workItemIds) {
        if (workItemIds.isEmpty()) {
            return Set.of();
        }
        return jdbc.sql("select id from work_management.work_item where workflow_name = :workflow and id in (:ids)")
                .param("workflow", workflow)
                .param("ids", workItemIds.stream().map(WorkItemId::value).toList())
                .query(java.util.UUID.class)
                .list()
                .stream()
                .map(WorkItemId::new)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    @Override
    public List<ChangeWork> changes(Collection<WorkItemId> workItemIds, Optional<Set<String>> projects) {
        return jdbc.sql("""
                        select w.id, %s, w.project, w.repository, i.received_at
                        from work_management.work_item w
                        join work_management.intent i on i.id = w.intent_id
                        where w.id = any(:ids) and w.review_number is null and w.diagnosis_commit is null and w.incident_commit is null and (:every or w.project = any(:projects))"""
                        .formatted(TITLE))
                .param("ids", workItemIds.stream().map(WorkItemId::value).toArray(UUID[]::new))
                .param("every", projects.isEmpty())
                .param("projects", names(projects))
                .query((row, _) -> new ChangeWork(
                        id(row), title(row), row.getString("project"), row.getString("repository"), received(row)))
                .list();
    }

    @Override
    public List<OpenCount> open(Optional<Set<String>> projects) {
        return jdbc.sql("""
                        select w.status, w.stage, w.workflow_name, w.workflow_version, count(*) as found
                        from work_management.work_item w
                        where w.status not in ('DONE', 'CANCELLED') and (:every or w.project = any(:projects))
                        group by w.status, w.stage, w.workflow_name, w.workflow_version""")
                .param("every", projects.isEmpty())
                .param("projects", names(projects))
                .query((row, _) -> new OpenCount(
                        WorkItemStatus.valueOf(row.getString("status")),
                        row.getString("stage"),
                        new WorkflowRef(row.getString("workflow_name"), row.getString("workflow_version")),
                        row.getInt("found")))
                .list();
    }

    @Override
    public List<BlockedWork> blocked(Optional<Set<String>> projects) {
        return jdbc.sql("""
                        select w.id, %s, w.project, w.repository, w.stage, w.blocked_reason, w.delivering, i.received_at
                        from work_management.work_item w
                        join work_management.intent i on i.id = w.intent_id
                        where w.status = 'BLOCKED' and (:every or w.project = any(:projects))"""
                        .formatted(TITLE))
                .param("every", projects.isEmpty())
                .param("projects", names(projects))
                .query((row, _) -> new BlockedWork(
                        id(row),
                        title(row),
                        row.getString("project"),
                        row.getString("repository"),
                        row.getString("stage"),
                        row.getString("blocked_reason"),
                        received(row),
                        WorkItem.actionsIn(
                                WorkItemStatus.BLOCKED, row.getString("stage"), row.getBoolean("delivering"))))
                .list();
    }

    private static String[] names(Optional<Set<String>> projects) {
        return projects.orElse(Set.of()).toArray(String[]::new);
    }

    private static WorkItemId id(ResultSet row) throws SQLException {
        return new WorkItemId(row.getObject("id", UUID.class));
    }

    private static String title(ResultSet row) throws SQLException {
        return row.getString("title").strip();
    }

    private static Instant received(ResultSet row) throws SQLException {
        return row.getObject("received_at", OffsetDateTime.class).toInstant();
    }
}
