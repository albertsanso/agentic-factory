package dev.asf.projectworkflow.persistence.workflowpublication;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference.SettingChange;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublicationRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code project_workflow.workflow_publication}. */
@Repository
public class WorkflowPublicationRepositoryJdbc implements WorkflowPublicationRepository {

    private static final String PUBLICATIONS = "select * from project_workflow.workflow_publication ";

    private final JdbcClient jdbc;

    WorkflowPublicationRepositoryJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<WorkflowPublication> find(WorkflowRef ref) {
        return jdbc.sql(PUBLICATIONS + "where name = ? and version = ?")
                .params(ref.name(), ref.version())
                .query(WorkflowPublicationRepositoryJdbc::publication)
                .optional();
    }

    @Override
    public List<WorkflowPublication> all() {
        return jdbc.sql(PUBLICATIONS + "order by name, version")
                .query(WorkflowPublicationRepositoryJdbc::publication)
                .list();
    }

    private static WorkflowPublication publication(ResultSet row, int number) throws SQLException {
        var settings = texts(row, "changed_settings");
        var from = texts(row, "changed_from");
        var to = texts(row, "changed_to");
        var retired = row.getTimestamp("retired_at");
        return new WorkflowPublication(
                new WorkflowRef(row.getString("name"), row.getString("version")),
                new WorkflowRef(row.getString("base_name"), row.getString("base_version")),
                row.getString("title"),
                row.getString("use_text"),
                row.getString("published_by"),
                row.getTimestamp("published_at").toInstant(),
                row.getString("reason"),
                new WorkflowDifference(
                        IntStream.range(0, settings.length)
                                .mapToObj(i -> new SettingChange(settings[i], from[i], to[i]))
                                .toList(),
                        List.of(texts(row, "less_control"))),
                row.getString("retired_by"),
                retired == null ? null : retired.toInstant(),
                row.getString("retire_reason"));
    }

    private static String[] texts(ResultSet row, String column) throws SQLException {
        return (String[]) row.getArray(column).getArray();
    }
}
