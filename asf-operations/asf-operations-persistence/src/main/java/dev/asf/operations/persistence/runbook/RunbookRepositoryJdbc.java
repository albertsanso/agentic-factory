package dev.asf.operations.persistence.runbook;

import dev.asf.operations.api.RunbookApproved;
import dev.asf.operations.core.domain.event.RunbookApprovedEvent;
import dev.asf.operations.core.domain.model.Runbook;
import dev.asf.operations.core.domain.model.RunbookAction;
import dev.asf.operations.core.domain.port.RunbookRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class RunbookRepositoryJdbc implements RunbookRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient jdbc;
    private final Outbox outbox;

    RunbookRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Runbook> find(String name, String version) {
        return jdbc.sql("select * from operations.runbook where name = ? and version = ?")
                .params(name, version)
                .query((row, _) -> runbook(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Runbook> all() {
        return jdbc.sql("select * from operations.runbook order by name, version")
                .query((row, _) -> runbook(row))
                .list();
    }

    @Override
    @Transactional
    public boolean add(Runbook runbook) {
        return jdbc.sql("""
                        insert into operations.runbook (name, version, repository, actions)
                        values (?, ?, ?, cast(? as jsonb)) on conflict do nothing""")
                        .params(
                                runbook.name(), runbook.version(), runbook.repository(),
                                JSON.writeValueAsString(runbook.actions()))
                        .update()
                > 0;
    }

    @Override
    @Transactional
    public void approve(Runbook runbook) {
        var approval = runbook.approval();
        var stored = jdbc.sql("""
                        update operations.runbook set approved_by = ?, approval_reason = ?, approved_at = ?
                        where name = ? and version = ? and approved_by is null""")
                .params(
                        approval.by(), approval.reason(), Timestamp.from(approval.at()), runbook.name(),
                        runbook.version())
                .update();
        if (stored > 0) {
            runbook.getEvents().stream().map(RunbookRepositoryJdbc::published).forEach(outbox::append);
        }
    }

    private static Runbook runbook(ResultSet row) throws SQLException {
        var by = row.getString("approved_by");
        return Runbook.createExisting(
                row.getString("name"),
                row.getString("version"),
                row.getString("repository"),
                JSON.readValue(row.getString("actions"), new TypeReference<List<RunbookAction>>() {}),
                by == null
                        ? null
                        : new Runbook.Approval(
                                by, row.getString("approval_reason"), row.getTimestamp("approved_at").toInstant()));
    }

    private static DomainEvent published(Event event) {
        return switch (event) {
            case RunbookApprovedEvent e -> new RunbookApproved(
                    e.runbook().name(), e.runbook().version(), e.runbook().repository(), e.runbook().digest(),
                    e.runbook().approval().by());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
