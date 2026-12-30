package dev.asf.workmanagement.persistence.iteration;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.platform.messaging.Outbox;
import dev.asf.workmanagement.core.IterationReport;
import dev.asf.workmanagement.core.domain.model.Capacity;
import dev.asf.workmanagement.core.domain.model.CarriedWork;
import dev.asf.workmanagement.core.domain.model.Commitment;
import dev.asf.workmanagement.core.domain.model.Deferral;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.workmanagement.core.domain.model.Judgment;
import dev.asf.workmanagement.core.domain.model.Proposal;
import dev.asf.workmanagement.core.domain.model.ProposalCandidate;
import dev.asf.workmanagement.core.domain.model.ScopeChange;
import dev.asf.workmanagement.core.domain.model.ScopeDecision;
import dev.asf.workmanagement.core.domain.model.Submission;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.persistence.workitem.WorkItemRepositoryJpa;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** {@code work_management.iteration} and what belongs to it. Plain JDBC. */
@Repository
public class IterationRepositoryJdbc implements IterationRepository {

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final JsonMapper json;

    IterationRepositoryJdbc(JdbcClient jdbc, Outbox outbox, JsonMapper json) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.json = json;
    }

    @Override
    @Transactional
    public int nextIteration(String project) {
        return jdbc.sql("""
                        update work_management.project_planning set last_iteration = last_iteration + 1
                        where project = ? returning last_iteration""")
                .param(project)
                .query(Integer.class)
                .single();
    }

    @Override
    @Transactional
    public void save(Iteration iteration) {
        var state = iteration.state();
        var submission = state.submission();
        jdbc.sql("""
                        insert into work_management.iteration
                            (project, number, goal, weeks, review_hours, agent_budget_usd, review_minutes,
                             cost_per_work_item_usd, status, revision, submitted_digest, submitted_roles, submitted_by,
                             submitted_at, workflow_name, workflow_version, started_at, ends_at, ended_at, closed_at,
                             submitted_signature)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (project, number) do update
                        set goal = excluded.goal, weeks = excluded.weeks, review_hours = excluded.review_hours,
                            agent_budget_usd = excluded.agent_budget_usd, review_minutes = excluded.review_minutes,
                            cost_per_work_item_usd = excluded.cost_per_work_item_usd, status = excluded.status,
                            revision = excluded.revision, submitted_digest = excluded.submitted_digest,
                            submitted_roles = excluded.submitted_roles, submitted_by = excluded.submitted_by,
                            submitted_at = excluded.submitted_at, workflow_name = excluded.workflow_name,
                            workflow_version = excluded.workflow_version, started_at = excluded.started_at,
                            ends_at = excluded.ends_at, ended_at = excluded.ended_at, closed_at = excluded.closed_at,
                            submitted_signature = excluded.submitted_signature""")
                .params(
                        state.project(),
                        state.number(),
                        state.goal(),
                        state.weeks(),
                        state.capacity().reviewHours(),
                        state.capacity().agentBudgetUsd(),
                        state.capacity().reviewMinutesPerWorkItem(),
                        state.capacity().costPerWorkItemUsd(),
                        state.status().name(),
                        state.revision(),
                        submission == null ? null : submission.digest(),
                        submission == null ? null : submission.requiredRoles().toArray(String[]::new),
                        submission == null ? null : submission.submittedBy(),
                        submission == null ? null : at(submission.submittedAt()),
                        state.workflow() == null ? null : state.workflow().name(),
                        state.workflow() == null ? null : state.workflow().version(),
                        at(state.startedAt()),
                        at(state.endsAt()),
                        at(state.endedAt()),
                        at(state.closedAt()),
                        submission != null && submission.needsSignature())
                .update();
        for (var table : List.of(
                "iteration_commitment", "iteration_removal", "iteration_decision", "iteration_carried_work")) {
            jdbc.sql("delete from work_management.%s where project = ? and number = ?".formatted(table))
                    .params(state.project(), state.number())
                    .update();
        }
        saveParts(state);
        iteration.getEvents().stream().map(WorkItemRepositoryJpa::published).forEach(outbox::append);
    }

    private void saveParts(Iteration.State state) {
        int position = 0;
        for (var commitment : state.commitments()) {
            jdbc.sql("""
                            insert into work_management.iteration_commitment
                                (project, number, position, requirement, version, chosen_by, carried_over)
                            values (?, ?, ?, ?, ?, ?, ?)""")
                    .params(
                            state.project(),
                            state.number(),
                            position++,
                            commitment.requirement(),
                            commitment.version(),
                            commitment.chosenBy(),
                            commitment.carriedOver())
                    .update();
        }
        state.removed().forEach((requirement, person) -> jdbc.sql("""
                        insert into work_management.iteration_removal (project, number, requirement, removed_by)
                        values (?, ?, ?, ?)""")
                .params(state.project(), state.number(), requirement, person)
                .update());
        position = 0;
        for (var decision : state.submission() == null ? List.<ScopeDecision>of() : state.submission().decisions()) {
            jdbc.sql("""
                            insert into work_management.iteration_decision
                                (project, number, position, role, person, approved, comment, decided_at,
                                 meaning)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(
                            state.project(),
                            state.number(),
                            position++,
                            decision.role(),
                            decision.person(),
                            decision.approved(),
                            decision.comment(),
                            at(decision.decidedAt()),
                            decision.meaning())
                    .update();
        }
        state.carriedWork().forEach(work -> jdbc.sql("""
                        insert into work_management.iteration_carried_work (project, number, work_item_id, cost_usd)
                        values (?, ?, ?, ?)""")
                .params(state.project(), state.number(), work.workItem().value(), work.costUsd())
                .update());
    }

    /** What it is about never changes; its status does, and decisions are only added. */
    @Override
    @Transactional
    public void save(ScopeChange change) {
        var submission = change.submission();
        var isNew = jdbc.sql("""
                        insert into work_management.scope_change
                            (project, iteration, id, requirement, from_version, to_version, status, submitted_digest,
                             submitted_roles, submitted_by, submitted_at, submitted_signature)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (project, iteration, id) do update set status = excluded.status
                        returning (xmax = 0)""")
                .params(
                        change.project(),
                        change.iteration(),
                        change.id(),
                        change.requirement(),
                        change.from(),
                        change.to(),
                        change.status().name(),
                        submission.digest(),
                        submission.requiredRoles().toArray(String[]::new),
                        submission.submittedBy(),
                        at(submission.submittedAt()),
                        submission.needsSignature())
                .query(Boolean.class)
                .single();
        if (isNew) {
            change.cancels().forEach((id, cancelled) -> jdbc.sql("""
                            insert into work_management.scope_change_work
                                (project, iteration, change, work_item_id, cancelled) values (?, ?, ?, ?, ?)""")
                    .params(change.project(), change.iteration(), change.id(), id.value(), cancelled)
                    .update());
        }
        int position = 0;
        for (var decision : submission.decisions()) {
            jdbc.sql("""
                            insert into work_management.scope_change_decision
                                (project, iteration, change, position, role, person, approved, comment, decided_at,
                                 meaning)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing""")
                    .params(
                            change.project(),
                            change.iteration(),
                            change.id(),
                            position++,
                            decision.role(),
                            decision.person(),
                            decision.approved(),
                            decision.comment(),
                            at(decision.decidedAt()),
                            decision.meaning())
                    .update();
        }
        change.getEvents().stream().map(WorkItemRepositoryJpa::published).forEach(outbox::append);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<ScopeChange> changes(String project, int iteration) {
        return readChanges("where c.project = ? and c.iteration = ? order by c.id", project, iteration);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<ScopeChange> submittedChanges() {
        return readChanges("""
                join work_management.iteration i on i.project = c.project and i.number = c.iteration
                where c.status = 'SUBMITTED' and i.status = 'ACTIVE' order by c.submitted_at""");
    }

    private List<ScopeChange> readChanges(String where, Object... params) {
        return jdbc.sql("select c.* from work_management.scope_change c " + where)
                .params(params)
                .query((row, _) -> change(row))
                .list();
    }

    private ScopeChange change(ResultSet row) throws SQLException {
        var project = row.getString("project");
        var iteration = row.getInt("iteration");
        var id = row.getInt("id");
        return ScopeChange.createExisting(
                project,
                iteration,
                id,
                row.getInt("requirement"),
                row.getObject("from_version", Integer.class),
                row.getObject("to_version", Integer.class),
                partsOfChange("scope_change_work", "work_item_id", project, iteration, id, (part, _) -> Map.entry(
                                new WorkItemId(part.getObject("work_item_id", UUID.class)),
                                part.getBoolean("cancelled")))
                        .stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)),
                new Submission(
                        row.getString("submitted_digest"),
                        List.of((String[]) row.getArray("submitted_roles").getArray()),
                        row.getString("submitted_by"),
                        instant(row, "submitted_at"),
                        partsOfChange(
                                "scope_change_decision", "position", project, iteration, id,
                                (part, _) -> decision(part)),
                        row.getBoolean("submitted_signature")),
                ScopeChange.Status.valueOf(row.getString("status")));
    }

    private <T> List<T> partsOfChange(
            String table, String order, String project, int iteration, int change, RowMapper<T> mapper) {
        return jdbc.sql("""
                        select * from work_management.%s
                        where project = ? and iteration = ? and change = ? order by %s""".formatted(table, order))
                .params(project, iteration, change)
                .query(mapper)
                .list();
    }

    private static ScopeDecision decision(ResultSet part) throws SQLException {
        return new ScopeDecision(
                part.getString("role"),
                part.getString("person"),
                part.getBoolean("approved"),
                part.getString("comment"),
                instant(part, "decided_at"),
                part.getString("meaning"));
    }

    @Override
    @Transactional
    public void save(Proposal proposal) {
        jdbc.sql("""
                        insert into work_management.iteration_proposal
                            (id, project, iteration, requested_by, requested_at, revision, candidates, left_out, status,
                             reason, judgments, deferrals)
                        values (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?::jsonb, ?::jsonb)
                        on conflict (id) do update
                        set status = excluded.status, reason = excluded.reason, judgments = excluded.judgments,
                            deferrals = excluded.deferrals""")
                .params(
                        proposal.id().value(),
                        proposal.project(),
                        proposal.iteration(),
                        proposal.requestedBy(),
                        at(proposal.requestedAt()),
                        proposal.revision(),
                        json.writeValueAsString(proposal.candidates()),
                        proposal.leftOut().toArray(Integer[]::new),
                        proposal.status().name(),
                        proposal.reason(),
                        json.writeValueAsString(proposal.judgments()),
                        json.writeValueAsString(proposal.deferrals()))
                .update();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Proposal> findProposal(WorkItemId id) {
        return jdbc.sql("select * from work_management.iteration_proposal where id = ?")
                .param(id.value())
                .query((row, _) -> proposal(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Proposal> proposals(String project, int iteration) {
        return jdbc.sql("""
                        select * from work_management.iteration_proposal
                        where project = ? and iteration = ? order by requested_at desc, id""")
                .params(project, iteration)
                .query((row, _) -> proposal(row))
                .list();
    }

    private Proposal proposal(ResultSet row) throws SQLException {
        return Proposal.createExisting(
                new WorkItemId(row.getObject("id", UUID.class)),
                row.getString("project"),
                row.getInt("iteration"),
                row.getString("requested_by"),
                instant(row, "requested_at"),
                row.getInt("revision"),
                list(row, "candidates", ProposalCandidate[].class),
                List.of((Integer[]) row.getArray("left_out").getArray()),
                Proposal.Status.valueOf(row.getString("status")),
                row.getString("reason"),
                list(row, "judgments", Judgment[].class),
                list(row, "deferrals", Deferral[].class));
    }

    private <T> List<T> list(ResultSet row, String column, Class<T[]> type) throws SQLException {
        return List.of(json.readValue(row.getString(column), type));
    }

    @Override
    @Transactional
    public void saveReport(String project, int number, IterationReport report) {
        jdbc.sql("update work_management.iteration set report = ?::jsonb where project = ? and number = ?")
                .params(json.writeValueAsString(report), project, number)
                .update();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<IterationReport> findReport(String project, int number) {
        return jdbc.sql("""
                        select report::text from work_management.iteration
                        where project = ? and number = ? and report is not null""")
                .params(project, number)
                .query(String.class)
                .optional()
                .map(report -> json.readValue(report, IterationReport.class));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Iteration> findIteration(String project, int number) {
        return read("where project = ? and number = ?", project, number).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Iteration> iterations(String project) {
        return read("where project = ? order by number desc", project);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Iteration> planned(String project) {
        return read("where project = ? and status in ('PLANNED', 'SUBMITTED')", project).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Iteration> running(String project) {
        return read("where project = ? and status in ('ACTIVE', 'IN_REVIEW')", project).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Iteration> submitted() {
        return read("where status = 'SUBMITTED' order by submitted_at");
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Iteration> active() {
        return read("where status = 'ACTIVE' order by ends_at, project");
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Iteration> overdue(Instant now) {
        return read("where status = 'ACTIVE' and ends_at <= ? order by ends_at", at(now));
    }

    private List<Iteration> read(String where, Object... params) {
        return jdbc.sql("select * from work_management.iteration " + where)
                .params(params)
                .query((row, _) -> iteration(row))
                .list();
    }

    private Iteration iteration(ResultSet row) throws SQLException {
        var project = row.getString("project");
        var number = row.getInt("number");
        var workflow = row.getString("workflow_name");
        return Iteration.createExisting(new Iteration.State(
                project,
                number,
                row.getString("goal"),
                row.getInt("weeks"),
                new Capacity(
                        row.getBigDecimal("review_hours"),
                        row.getBigDecimal("agent_budget_usd"),
                        row.getInt("review_minutes"),
                        row.getBigDecimal("cost_per_work_item_usd")),
                IterationStatus.valueOf(row.getString("status")),
                row.getInt("revision"),
                parts("iteration_commitment", "position", project, number, (part, _) -> new Commitment(
                        part.getInt("requirement"),
                        part.getInt("version"),
                        part.getString("chosen_by"),
                        part.getBoolean("carried_over"))),
                parts("iteration_removal", "requirement", project, number, (part, _) ->
                                Map.entry(part.getInt("requirement"), part.getString("removed_by")))
                        .stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)),
                row.getString("submitted_digest") == null
                        ? null
                        : new Submission(
                                row.getString("submitted_digest"),
                                List.of((String[]) row.getArray("submitted_roles").getArray()),
                                row.getString("submitted_by"),
                                instant(row, "submitted_at"),
                                parts("iteration_decision", "position", project, number, (part, _) -> decision(part)),
                                row.getBoolean("submitted_signature")),
                workflow == null ? null : new WorkflowRef(workflow, row.getString("workflow_version")),
                instant(row, "started_at"),
                instant(row, "ends_at"),
                instant(row, "ended_at"),
                instant(row, "closed_at"),
                parts("iteration_carried_work", "work_item_id", project, number, (part, _) -> new CarriedWork(
                        new WorkItemId(part.getObject("work_item_id", UUID.class)), part.getBigDecimal("cost_usd")))));
    }

    private <T> List<T> parts(String table, String order, String project, int number, RowMapper<T> mapper) {
        return jdbc.sql("select * from work_management.%s where project = ? and number = ? order by %s"
                        .formatted(table, order))
                .params(project, number)
                .query(mapper)
                .list();
    }

    private static OffsetDateTime at(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var found = row.getObject(column, OffsetDateTime.class);
        return found == null ? null : found.toInstant();
    }
}
