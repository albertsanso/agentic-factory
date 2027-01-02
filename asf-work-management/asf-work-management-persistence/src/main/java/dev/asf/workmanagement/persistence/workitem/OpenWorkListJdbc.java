package dev.asf.workmanagement.persistence.workitem;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.OpenWork;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.OpenWorkList;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** One statement, as what a requirement says is needed for its work items only. */
@Repository
public class OpenWorkListJdbc implements OpenWorkList {

    private final JdbcClient jdbc;

    OpenWorkListJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<OpenWork> of(String repository, Optional<Set<String>> projects) {
        if (projects.filter(Set::isEmpty).isPresent()) {
            return List.of();
        }
        // The pieces of a split requirement share its description, so that it says nothing about one of them.
        var statement = jdbc.sql("""
                        select w.id, split_part(ltrim(w.description, E' \\t\\r\\n'), E'\\n', 1) as title,
                               coalesce(
                                   c.title || E'\\n\\n' || c.instructions,
                                   case when v.is_split then s.title || E'\\n\\n' || s.text
                                        else v.title || E'\\n\\n' || v.description end,
                                   i.issue_text,
                                   w.description) as text,
                               w.status, w.stage, w.workflow_name, w.workflow_version, i.requester, i.received_at
                        from work_management.work_item w
                        join work_management.intent i on i.id = w.intent_id
                        left join work_management.requirement_version v
                            on v.project = w.project and v.number = w.requirement and v.version = w.requirement_version
                        left join work_management.requirement_slice s
                            on s.project = v.project and s.number = v.number and s.version = v.version
                            and s.id = w.requirement_slice
                        left join work_management.campaign c on c.id = w.campaign
                        where w.repository = :repository
                          and w.status not in ('DONE', 'CANCELLED')
                          and w.review_number is null
                          and w.diagnosis_commit is null
                          and w.incident_commit is null
                          %s""".formatted(projects.isPresent() ? "and w.project in (:projects)" : ""))
                .param("repository", repository);
        if (projects.isPresent()) {
            statement = statement.param("projects", projects.get());
        }
        return statement
                .query((row, _) -> new OpenWork(
                        new WorkItemId(row.getObject("id", UUID.class)),
                        row.getString("title").strip(),
                        row.getString("text"),
                        WorkItemStatus.valueOf(row.getString("status")),
                        row.getString("stage"),
                        new WorkflowRef(row.getString("workflow_name"), row.getString("workflow_version")),
                        row.getString("requester"),
                        row.getObject("received_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}
