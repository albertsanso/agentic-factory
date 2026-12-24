package dev.asf.workmanagement.persistence.workitem;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.PageStart;
import dev.asf.workmanagement.core.WorkItemSummary;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.WorkItemList;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Plain SQL, as each filter that is not set stays out of the statement. */
@Repository
public class WorkItemListJdbc implements WorkItemList {

    private final JdbcClient jdbc;

    WorkItemListJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<WorkItemSummary> find(
            Optional<Set<String>> projects,
            String repository,
            String stage,
            Boolean started,
            Set<WorkItemStatus> statuses,
            PageStart before,
            int limit) {
        if (projects.filter(Set::isEmpty).isPresent()) {
            return List.of();
        }
        var conditions = new ArrayList<String>();
        if (projects.isPresent()) {
            conditions.add("w.project in (:projects)");
        }
        if (repository != null) {
            conditions.add("w.repository = :repository");
        }
        if (stage != null) {
            conditions.add("w.stage = :stage");
        }
        if (started != null) {
            conditions.add(started ? "w.stage is not null" : "w.stage is null");
        }
        if (!statuses.isEmpty()) {
            conditions.add("w.status in (:statuses)");
        }
        if (before != null) {
            conditions.add("(i.received_at, w.id) < (:receivedAt, :id)");
        }
        var statement = jdbc.sql("""
                        select w.id, w.repository, w.project, split_part(ltrim(w.description, E' \\t\\r\\n'), E'\\n', 1) as title,
                               w.status, w.stage, w.blocked_reason, i.requester, i.received_at
                        from work_management.work_item w
                        join work_management.intent i on i.id = w.intent_id
                        %s
                        order by i.received_at desc, w.id desc
                        limit :limit""".formatted(
                        conditions.isEmpty() ? "" : "where " + String.join(" and ", conditions)))
                .param("limit", limit);
        if (projects.isPresent()) {
            statement = statement.param("projects", projects.get());
        }
        if (repository != null) {
            statement = statement.param("repository", repository);
        }
        if (stage != null) {
            statement = statement.param("stage", stage);
        }
        if (!statuses.isEmpty()) {
            statement = statement.param("statuses", statuses.stream().map(Enum::name).toList());
        }
        if (before != null) {
            statement = statement
                    .param("receivedAt", before.receivedAt().atOffset(ZoneOffset.UTC))
                    .param("id", before.id().value());
        }
        return statement
                .query((row, _) -> new WorkItemSummary(
                        new WorkItemId(row.getObject("id", UUID.class)),
                        row.getString("repository"),
                        row.getString("project"),
                        row.getString("title").strip(),
                        WorkItemStatus.valueOf(row.getString("status")),
                        row.getString("stage"),
                        row.getString("blocked_reason"),
                        row.getString("requester"),
                        row.getObject("received_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}
