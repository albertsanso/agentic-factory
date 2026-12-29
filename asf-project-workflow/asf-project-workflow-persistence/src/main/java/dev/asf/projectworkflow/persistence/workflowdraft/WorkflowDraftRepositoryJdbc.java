package dev.asf.projectworkflow.persistence.workflowdraft;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.DraftContent;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.port.WorkflowDraftRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** {@code project_workflow.workflow_draft}, with the content as JSON. */
@Repository
public class WorkflowDraftRepositoryJdbc implements WorkflowDraftRepository {

    private static final String DRAFTS = "select * from project_workflow.workflow_draft ";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    WorkflowDraftRepositoryJdbc(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        // A draft that was saved before a flag existed has no value for it, which means no.
        this.json = json.rebuild()
                .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .build();
    }

    @Override
    public Optional<WorkflowDraft> find(String name) {
        return jdbc.sql(DRAFTS + "where name = ?").param(name).query(this::draft).optional();
    }

    @Override
    public List<WorkflowDraft> all() {
        return jdbc.sql(DRAFTS + "order by name").query(this::draft).list();
    }

    @Override
    public boolean save(WorkflowDraft draft) {
        // A new one only if there is none, and another only in place of the revision before it, in one statement.
        var statement = draft.revision() == 1
                ? """
                        insert into project_workflow.workflow_draft
                            (name, base_name, base_version, title, use_text, content, projects, revision,
                             changed_by, changed_at)
                        values (:name, :baseName, :baseVersion, :title, :use, :content, :projects, :revision,
                                :changedBy, :changedAt)
                        on conflict (name) do nothing"""
                : """
                        update project_workflow.workflow_draft
                        set base_name = :baseName, base_version = :baseVersion, title = :title, use_text = :use,
                            content = :content, projects = :projects, revision = :revision,
                            changed_by = :changedBy, changed_at = :changedAt
                        where name = :name and revision = :revision - 1""";
        return jdbc.sql(statement)
                        .param("name", draft.name())
                        .param("baseName", draft.base().name())
                        .param("baseVersion", draft.base().version())
                        .param("title", draft.title())
                        .param("use", draft.use())
                        .param("content", json.writeValueAsString(draft.content()))
                        .param("projects", draft.projects().toArray(String[]::new))
                        .param("revision", draft.revision())
                        .param("changedBy", draft.changedBy())
                        .param("changedAt", Timestamp.from(draft.changedAt()))
                        .update()
                > 0;
    }

    @Override
    public void delete(String name) {
        jdbc.sql("delete from project_workflow.workflow_draft where name = ?").param(name).update();
    }

    private WorkflowDraft draft(ResultSet row, int number) throws SQLException {
        return new WorkflowDraft(
                row.getString("name"),
                new WorkflowRef(row.getString("base_name"), row.getString("base_version")),
                row.getString("title"),
                row.getString("use_text"),
                json.readValue(row.getString("content"), DraftContent.class),
                new TreeSet<>(List.of((String[]) row.getArray("projects").getArray())),
                row.getInt("revision"),
                row.getString("changed_by"),
                row.getTimestamp("changed_at").toInstant());
    }
}
