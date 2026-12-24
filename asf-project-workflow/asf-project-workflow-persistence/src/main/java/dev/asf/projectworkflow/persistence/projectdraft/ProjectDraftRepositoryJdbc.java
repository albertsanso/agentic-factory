package dev.asf.projectworkflow.persistence.projectdraft;

import dev.asf.projectworkflow.core.domain.model.ProjectDraft;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.ProjectDraftRepository;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code project_workflow.project_draft}. {@code ProjectRepositoryJdbc} removes the draft of a new project. */
@Repository
public class ProjectDraftRepositoryJdbc implements ProjectDraftRepository {

    private final JdbcClient jdbc;

    ProjectDraftRepositoryJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ProjectDraft> find(ProjectKey key) {
        return jdbc.sql("select key, content, changed_by, changed_at from project_workflow.project_draft where key = ?")
                .param(key.value())
                .query((row, _) -> new ProjectDraft(
                        new ProjectKey(row.getString("key")),
                        row.getString("content"),
                        row.getString("changed_by"),
                        row.getTimestamp("changed_at").toInstant()))
                .optional();
    }

    @Override
    public boolean save(ProjectDraft draft) {
        return jdbc.sql("""
                                insert into project_workflow.project_draft (key, content, changed_by, changed_at)
                                select :key, :content, :changedBy, :changedAt
                                where not exists (select from project_workflow.project where key = :key)
                                on conflict (key) do update
                                set content = excluded.content, changed_by = excluded.changed_by,
                                    changed_at = excluded.changed_at""")
                        .param("key", draft.key().value())
                        .param("content", draft.content())
                        .param("changedBy", draft.changedBy())
                        .param("changedAt", Timestamp.from(draft.changedAt()))
                        .update()
                > 0;
    }

    @Override
    public void delete(ProjectKey key) {
        jdbc.sql("delete from project_workflow.project_draft where key = ?").param(key.value()).update();
    }

    @Override
    public List<ProjectKey> keys() {
        return jdbc.sql("select key from project_workflow.project_draft order by key")
                .query(String.class)
                .list()
                .stream()
                .map(ProjectKey::new)
                .toList();
    }
}
