package dev.asf.changedelivery.persistence.releasedraft;

import dev.asf.changedelivery.core.domain.model.ReleaseDraft;
import dev.asf.changedelivery.core.domain.port.ReleaseDraftRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class ReleaseDraftRepositoryJdbc implements ReleaseDraftRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SELECT = "select * from change_delivery.release_draft ";

    private final JdbcClient jdbc;

    ReleaseDraftRepositoryJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<ReleaseDraft> find(UUID id) {
        return jdbc.sql(SELECT + "where id = ?")
                .param(id)
                .query((row, _) -> draft(row))
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<ReleaseDraft> latest(String project, int number) {
        return jdbc.sql(SELECT + "where project = ? and number = ? order by requested_at desc, id limit 1")
                .params(project, number)
                .query((row, _) -> draft(row))
                .optional();
    }

    @Override
    @Transactional
    public boolean insert(ReleaseDraft draft) {
        return jdbc.sql("""
                        insert into change_delivery.release_draft
                            (id, project, number, requested_by, requested_at, state, text, mentioned, failure)
                        values (?, ?, ?, ?, ?, ?, ?, cast(? as jsonb), ?)
                        on conflict do nothing""")
                .params(
                        draft.id(), draft.project(), draft.number(), draft.requestedBy(),
                        Timestamp.from(draft.requestedAt()), draft.state().name(), draft.text(), mentioned(draft),
                        draft.failure())
                .update() > 0;
    }

    @Override
    @Transactional
    public boolean end(ReleaseDraft draft) {
        return jdbc.sql("""
                        update change_delivery.release_draft
                        set state = ?, text = ?, mentioned = cast(? as jsonb), failure = ?
                        where id = ? and state = 'RUNNING'""")
                .params(draft.state().name(), draft.text(), mentioned(draft), draft.failure(), draft.id())
                .update() > 0;
    }

    private static String mentioned(ReleaseDraft draft) {
        return JSON.writeValueAsString(draft.mentioned().stream().map(WorkItemId::value).toList());
    }

    private static ReleaseDraft draft(ResultSet row) throws SQLException {
        return new ReleaseDraft(
                row.getObject("id", UUID.class),
                row.getString("project"),
                row.getInt("number"),
                row.getString("requested_by"),
                row.getTimestamp("requested_at").toInstant(),
                ReleaseDraft.State.valueOf(row.getString("state")),
                row.getString("text"),
                JSON.readValue(row.getString("mentioned"), new TypeReference<List<UUID>>() {}).stream()
                        .map(WorkItemId::new)
                        .toList(),
                row.getString("failure"));
    }
}
