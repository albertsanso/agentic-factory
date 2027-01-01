package dev.asf.workmanagement.persistence.requirement;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.platform.messaging.Outbox;
import dev.asf.workmanagement.core.RequirementWork;
import dev.asf.workmanagement.core.UnplannedWork;
import dev.asf.workmanagement.core.domain.model.AcceptanceCriterion;
import dev.asf.workmanagement.core.domain.model.CriterionCoverage;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementContent;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.RequirementLink;
import dev.asf.workmanagement.core.domain.model.RequirementVersion;
import dev.asf.workmanagement.core.domain.model.Slice;
import dev.asf.workmanagement.core.domain.model.Split;
import dev.asf.workmanagement.core.domain.model.WorkInForce;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import dev.asf.workmanagement.persistence.workitem.WorkItemRepositoryJpa;
import jakarta.persistence.EntityManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** The requirements with their versions, criteria and slices. Plain JDBC, a few statements for a whole backlog. */
@Repository
public class RequirementRepositoryJdbc implements RequirementRepository {

    /** One version of the requirement with this number. */
    private record Key(int number, int version) {}

    private final JdbcClient jdbc;
    private final EntityManager entities;
    private final Outbox outbox;

    RequirementRepositoryJdbc(JdbcClient jdbc, EntityManager entities, Outbox outbox) {
        this.jdbc = jdbc;
        this.entities = entities;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public int nextNumber(String project) {
        return jdbc.sql("""
                        update work_management.project_planning set last_requirement = last_requirement + 1
                        where project = ? returning last_requirement""")
                .param(project)
                .query(Integer.class)
                .single();
    }

    /** Only the latest version can be new or have another split. */
    @Override
    @Transactional
    public void save(Requirement requirement) {
        var inForce = requirement.inForce();
        var workflow = inForce == null ? null : inForce.workflow();
        jdbc.sql("""
                        insert into work_management.requirement
                            (project, number, level, parent, priority, owner, revision, in_force_version,
                             in_force_iteration, in_force_workflow_name, in_force_workflow_version)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (project, number) do update
                        set parent = excluded.parent, priority = excluded.priority, owner = excluded.owner,
                            revision = excluded.revision, in_force_version = excluded.in_force_version,
                            in_force_iteration = excluded.in_force_iteration,
                            in_force_workflow_name = excluded.in_force_workflow_name,
                            in_force_workflow_version = excluded.in_force_workflow_version""")
                .params(
                        requirement.project(),
                        requirement.number(),
                        requirement.level().name(),
                        requirement.parent(),
                        requirement.priority(),
                        requirement.owner(),
                        requirement.revision(),
                        inForce == null ? null : inForce.version(),
                        inForce == null ? null : inForce.iteration(),
                        workflow == null ? null : workflow.name(),
                        workflow == null ? null : workflow.version())
                .update();
        saveLatest(requirement);
        requirement.getEvents().stream().map(WorkItemRepositoryJpa::published).forEach(outbox::append);
    }

    private void saveLatest(Requirement requirement) {
        var version = requirement.latest();
        var content = version.content();
        var isNew = jdbc.sql("""
                        insert into work_management.requirement_version
                            (project, number, version, title, description, repository, depends_on, author, written_at,
                             is_split)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, false)
                        on conflict do nothing""")
                        .params(
                                requirement.project(),
                                requirement.number(),
                                version.number(),
                                content.title(),
                                content.description(),
                                content.repository(),
                                content.dependsOn().toArray(Integer[]::new),
                                version.author(),
                                version.writtenAt().atOffset(ZoneOffset.UTC))
                        .update()
                > 0;
        if (isNew) {
            for (int position = 0; position < content.criteria().size(); position++) {
                var criterion = content.criteria().get(position);
                jdbc.sql("""
                                insert into work_management.requirement_criterion
                                    (project, number, version, position, id, text) values (?, ?, ?, ?, ?, ?)""")
                        .params(
                                requirement.project(),
                                requirement.number(),
                                version.number(),
                                position,
                                criterion.id(),
                                criterion.text())
                        .update();
            }
        }
        saveSplit(requirement, version);
    }

    private void saveSplit(Requirement requirement, RequirementVersion version) {
        jdbc.sql("""
                        delete from work_management.requirement_slice
                        where project = ? and number = ? and version = ?""")
                .params(requirement.project(), requirement.number(), version.number())
                .update();
        var split = version.split();
        jdbc.sql("""
                        update work_management.requirement_version set is_split = ?, split_author = ?
                        where project = ? and number = ? and version = ?""")
                .params(
                        split != null,
                        split == null ? null : split.author(),
                        requirement.project(),
                        requirement.number(),
                        version.number())
                .update();
        if (split == null) {
            return;
        }
        for (int position = 0; position < split.slices().size(); position++) {
            var slice = split.slices().get(position);
            jdbc.sql("""
                            insert into work_management.requirement_slice
                                (project, number, version, position, id, title, text, criteria, depends_on)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(
                            requirement.project(),
                            requirement.number(),
                            version.number(),
                            position,
                            slice.id(),
                            slice.title(),
                            slice.text(),
                            slice.criteria().toArray(String[]::new),
                            slice.dependsOn().toArray(String[]::new))
                    .update();
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Requirement> find(String project, int number) {
        return read(project, number).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Requirement> all(String project) {
        return read(project, null);
    }

    /** From several tables, so in one snapshot: a requirement that is stored meanwhile would lack its versions. */
    private List<Requirement> read(String project, Integer number) {
        var criteria = new HashMap<Key, List<AcceptanceCriterion>>();
        select("requirement_criterion", "position", project, number)
                .query((row, _) -> criteria.computeIfAbsent(key(row), _ -> new ArrayList<>())
                        .add(new AcceptanceCriterion(row.getString("id"), row.getString("text"))))
                .list();
        var slices = new HashMap<Key, List<Slice>>();
        select("requirement_slice", "position", project, number)
                .query((row, _) -> slices.computeIfAbsent(key(row), _ -> new ArrayList<>())
                        .add(new Slice(
                                row.getString("id"),
                                row.getString("title"),
                                row.getString("text"),
                                texts(row, "criteria"),
                                texts(row, "depends_on"))))
                .list();
        var versions = new HashMap<Integer, List<RequirementVersion>>();
        select("requirement_version", "version", project, number)
                .query((row, _) -> {
                    var key = key(row);
                    return versions.computeIfAbsent(key.number(), _ -> new ArrayList<>())
                            .add(new RequirementVersion(
                                    key.version(),
                                    new RequirementContent(
                                            row.getString("title"),
                                            row.getString("description"),
                                            row.getString("repository"),
                                            List.of((Integer[]) row.getArray("depends_on").getArray()),
                                            criteria.getOrDefault(key, List.of())),
                                    row.getBoolean("is_split")
                                            ? new Split(row.getString("split_author"), slices.get(key))
                                            : null,
                                    row.getString("author"),
                                    row.getObject("written_at", OffsetDateTime.class).toInstant()));
                })
                .list();
        return select("requirement", "number", project, number)
                .query((row, _) -> Requirement.createExisting(
                        project,
                        row.getInt("number"),
                        RequirementLevel.valueOf(row.getString("level")),
                        row.getObject("parent", Integer.class),
                        row.getObject("priority", Integer.class),
                        row.getString("owner"),
                        versions.get(row.getInt("number")),
                        inForce(row),
                        row.getInt("revision")))
                .list();
    }

    private JdbcClient.StatementSpec select(String table, String order, String project, Integer number) {
        return jdbc.sql("""
                        select * from work_management.%s
                        where project = ? and (?::integer is null or number = ?) order by number, %s"""
                        .formatted(table, order))
                .params(project, number, number);
    }

    private static Key key(ResultSet row) throws SQLException {
        return new Key(row.getInt("number"), row.getInt("version"));
    }

    private static WorkInForce inForce(ResultSet row) throws SQLException {
        var version = row.getObject("in_force_version", Integer.class);
        if (version == null) {
            return null;
        }
        var workflow = row.getString("in_force_workflow_name");
        return new WorkInForce(
                version,
                row.getObject("in_force_iteration", Integer.class),
                workflow == null ? null : new WorkflowRef(workflow, row.getString("in_force_workflow_version")));
    }

    @Override
    @Transactional(readOnly = true)
    public List<RequirementWork> work(String project) {
        // Work items are written with JPA: what this transaction did so far must be in the tables.
        entities.flush();
        var coverage = new HashMap<UUID, Map<String, CriterionCoverage>>();
        jdbc.sql("""
                        select c.work_item_id, c.criterion, c.covered, c.tests
                        from work_management.criterion_coverage c
                        join work_management.work_item w on w.id = c.work_item_id
                        where w.project = ? and w.requirement is not null""")
                .param(project)
                .query((row, _) -> coverage.computeIfAbsent(
                                row.getObject("work_item_id", UUID.class), _ -> new HashMap<>())
                        .put(
                                row.getString("criterion"),
                                new CriterionCoverage(row.getBoolean("covered"), texts(row, "tests"))))
                .list();
        return jdbc.sql("""
                        select w.id, w.requirement, w.requirement_version, w.requirement_slice, w.requirement_criteria,
                               w.requirement_iteration, w.status, split_part(w.description, E'\\n', 1) as title,
                               p.version as deployed_in, p.work_item_id is not null as in_production
                        from work_management.work_item w
                        join work_management.intent i on i.id = w.intent_id
                        left join work_management.work_item_production p on p.work_item_id = w.id
                        where w.project = ? and w.requirement is not null
                        order by i.received_at, w.requirement, w.requirement_slice""")
                .param(project)
                .query((row, _) -> {
                    var id = row.getObject("id", UUID.class);
                    return new RequirementWork(
                            new WorkItemId(id),
                            new RequirementLink(
                                    row.getInt("requirement"),
                                    row.getInt("requirement_version"),
                                    row.getString("requirement_slice"),
                                    texts(row, "requirement_criteria"),
                                    row.getObject("requirement_iteration", Integer.class)),
                            row.getString("title"),
                            WorkItemStatus.valueOf(row.getString("status")),
                            coverage.getOrDefault(id, Map.of()),
                            row.getBoolean("in_production"),
                            row.getString("deployed_in"));
                })
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UnplannedWork> unplanned(String project, Instant from, Instant until) {
        entities.flush();
        return jdbc.sql("""
                        select w.id, w.status, split_part(ltrim(w.description, E' \\t\\r\\n'), E'\\n', 1) as title,
                               i.requester, i.urgent_reason
                        from work_management.work_item w
                        join work_management.intent i on i.id = w.intent_id
                        where w.project = ? and w.requirement is null and i.received_at >= ? and i.received_at < ?
                        order by i.received_at, w.id""")
                .params(project, from.atOffset(ZoneOffset.UTC), until.atOffset(ZoneOffset.UTC))
                .query((row, _) -> new UnplannedWork(
                        new WorkItemId(row.getObject("id", UUID.class)),
                        row.getString("title").strip(),
                        row.getString("requester"),
                        row.getString("urgent_reason"),
                        WorkItemStatus.valueOf(row.getString("status"))))
                .list();
    }

    private static List<String> texts(ResultSet row, String column) throws SQLException {
        return List.of((String[]) row.getArray(column).getArray());
    }
}
