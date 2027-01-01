package dev.asf.projectworkflow.persistence.project;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.platform.messaging.Outbox;
import dev.asf.projectworkflow.api.ProjectChanged;
import dev.asf.projectworkflow.api.ProjectSetUp;
import dev.asf.projectworkflow.api.ProjectSettingChange;
import dev.asf.projectworkflow.core.domain.model.AutomaticMerge;
import dev.asf.projectworkflow.core.domain.event.ProjectChangedEvent;
import dev.asf.projectworkflow.core.domain.event.ProjectSetUpEvent;
import dev.asf.projectworkflow.core.domain.model.IterationSettings;
import dev.asf.projectworkflow.core.domain.model.NextWorkflow;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectBudget;
import dev.asf.projectworkflow.core.domain.model.ProjectChange;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/** {@code project_workflow.project} and what belongs to it. Plain JDBC: the database decides who came first. */
@Repository
public class ProjectRepositoryJdbc implements ProjectRepository {

    private static final String PROJECTS = """
            select key, name, risk_class, workflow_name, workflow_version, work_item_usd, run_usd, revision,
                   iteration_weeks, iteration_review_hours, iteration_agent_budget_usd, review_minutes_per_work_item,
                   cost_per_work_item_usd, next_workflow_name, next_workflow_version, next_workflow_by,
                   automatic_merge_tier, automatic_merge_share
            from project_workflow.project
            """;

    private final JdbcClient jdbc;
    private final Outbox outbox;

    ProjectRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public Saved add(Project project) {
        var settings = project.settings();
        var added = jdbc.sql("""
                        insert into project_workflow.project
                            (key, name, risk_class, workflow_name, workflow_version, work_item_usd, run_usd, revision,
                             iteration_weeks, iteration_review_hours, iteration_agent_budget_usd,
                             review_minutes_per_work_item, cost_per_work_item_usd, automatic_merge_tier,
                             automatic_merge_share)
                        values (?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (key) do nothing""")
                .params(
                        project.key().value(),
                        settings.name(),
                        settings.riskClass(),
                        settings.workflow().name(),
                        settings.workflow().version(),
                        settings.budget().workItemUsd(),
                        settings.budget().runUsd(),
                        of(settings, IterationSettings::weeks),
                        of(settings, IterationSettings::reviewHours),
                        of(settings, IterationSettings::agentBudgetUsd),
                        of(settings, IterationSettings::reviewMinutesPerWorkItem),
                        of(settings, IterationSettings::costPerWorkItemUsd),
                        settings.automaticMerge() == null ? null : settings.automaticMerge().highestTier(),
                        settings.automaticMerge() == null ? null : settings.automaticMerge().reviewShare())
                .update();
        if (added == 0) {
            return Saved.KEY_TAKEN;
        }
        // The setup is over.
        jdbc.sql("delete from project_workflow.project_draft where key = ?")
                .param(project.key().value())
                .update();
        return storeParts(project);
    }

    @Override
    @Transactional
    public Saved update(Project project) {
        var settings = project.settings();
        // Locks the row, so the second of two changes at once finds another revision.
        var changed = jdbc.sql("""
                        update project_workflow.project
                        set name = ?, risk_class = ?, workflow_name = ?, workflow_version = ?,
                            work_item_usd = ?, run_usd = ?, iteration_weeks = ?, iteration_review_hours = ?,
                            iteration_agent_budget_usd = ?, review_minutes_per_work_item = ?,
                            cost_per_work_item_usd = ?, next_workflow_name = ?, next_workflow_version = ?,
                            next_workflow_by = ?, automatic_merge_tier = ?, automatic_merge_share = ?,
                            revision = revision + 1
                        where key = ? and revision = ?""")
                .params(
                        settings.name(),
                        settings.riskClass(),
                        settings.workflow().name(),
                        settings.workflow().version(),
                        settings.budget().workItemUsd(),
                        settings.budget().runUsd(),
                        of(settings, IterationSettings::weeks),
                        of(settings, IterationSettings::reviewHours),
                        of(settings, IterationSettings::agentBudgetUsd),
                        of(settings, IterationSettings::reviewMinutesPerWorkItem),
                        of(settings, IterationSettings::costPerWorkItemUsd),
                        project.next() == null ? null : project.next().ref().name(),
                        project.next() == null ? null : project.next().ref().version(),
                        project.next() == null ? null : project.next().by(),
                        settings.automaticMerge() == null ? null : settings.automaticMerge().highestTier(),
                        settings.automaticMerge() == null ? null : settings.automaticMerge().reviewShare(),
                        project.key().value(),
                        project.revision())
                .update();
        if (changed == 0) {
            return Saved.OUTDATED;
        }
        for (var table : List.of("project_repository", "project_approver", "project_approval", "project_member")) {
            jdbc.sql("delete from project_workflow." + table + " where project_key = ?")
                    .param(project.key().value())
                    .update();
        }
        return storeParts(project);
    }

    /** Null in continuous flow. */
    private static Object of(ProjectSettings settings, Function<IterationSettings, Object> value) {
        return settings.iterations() == null ? null : value.apply(settings.iterations());
    }

    private Saved storeParts(Project project) {
        var key = project.key().value();
        var settings = project.settings();
        // In alphabetical order, so that two projects that want the same ones do not wait for each other.
        for (var repository : settings.repositories()) {
            var taken = jdbc.sql("""
                            insert into project_workflow.project_repository (repository, project_key) values (?, ?)
                            on conflict (repository) do nothing""")
                    .params(repository, key)
                    .update();
            if (taken == 0) {
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                return Saved.REPOSITORY_TAKEN;
            }
        }
        for (var member : settings.members()) {
            jdbc.sql("insert into project_workflow.project_member (project_key, user_name) values (?, ?)")
                    .params(key, member)
                    .update();
        }
        settings.approvers().forEach((role, users) -> users.forEach(user -> jdbc.sql("""
                        insert into project_workflow.project_approver (project_key, role, user_name)
                        values (?, ?, ?)""")
                .params(key, role, user)
                .update()));
        settings.approvals().forEach((role, tier) -> jdbc.sql(
                        "insert into project_workflow.project_approval (project_key, role, tier) values (?, ?, ?)")
                .params(key, role, tier.level())
                .update());
        for (var event : project.getEvents()) {
            outbox.append(switch (event) {
                case ProjectSetUpEvent e -> new ProjectSetUp(e.project(), published(e.changes()), e.actor());
                case ProjectChangedEvent e -> new ProjectChanged(e.project(), published(e.changes()), e.actor());
                default -> throw new IllegalStateException("No published form of " + event.getClass());
            });
        }
        return Saved.SAVED;
    }

    private static List<ProjectSettingChange> published(List<ProjectChange> changes) {
        return changes.stream()
                .map(change -> new ProjectSettingChange(change.setting(), change.from(), change.to()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Project> find(ProjectKey key) {
        return jdbc.sql(PROJECTS + "where key = ?").param(key.value()).query(this::project).optional();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Project> findByRepository(String repository) {
        return jdbc.sql(PROJECTS + """
                        where key = (select r.project_key from project_workflow.project_repository r
                                     where r.repository = ?)""")
                .param(repository)
                .query(this::project)
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Project> all() {
        return jdbc.sql(PROJECTS + "order by key").query(this::project).list();
    }

    @Override
    public Set<ProjectKey> ofMember(String user) {
        return jdbc.sql("select project_key from project_workflow.project_member where user_name = ?")
                .param(user)
                .query(String.class)
                .list()
                .stream()
                .map(ProjectKey::new)
                .collect(Collectors.toUnmodifiableSet());
    }

    private Project project(ResultSet row, int number) throws SQLException {
        var key = row.getString("key");
        var approvers = new HashMap<String, Set<String>>();
        jdbc.sql("select role, user_name from project_workflow.project_approver where project_key = ?")
                .param(key)
                .query((r, _) -> Map.entry(r.getString("role"), r.getString("user_name")))
                .list()
                .forEach(e -> approvers.computeIfAbsent(e.getKey(), _ -> new HashSet<>()).add(e.getValue()));
        var approvals = jdbc.sql("select role, tier from project_workflow.project_approval where project_key = ?")
                .param(key)
                .query((r, _) -> Map.entry(r.getString("role"), new RiskTier(r.getInt("tier"))))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return Project.createExisting(
                new ProjectKey(key),
                new ProjectSettings(
                        row.getString("name"),
                        row.getString("risk_class"),
                        new WorkflowRef(row.getString("workflow_name"), row.getString("workflow_version")),
                        names("repository", "project_repository", key),
                        names("user_name", "project_member", key),
                        approvers,
                        approvals,
                        new ProjectBudget(row.getBigDecimal("work_item_usd"), row.getBigDecimal("run_usd")),
                        row.getObject("iteration_weeks") == null
                                ? null
                                : new IterationSettings(
                                        row.getInt("iteration_weeks"),
                                        row.getBigDecimal("iteration_review_hours"),
                                        row.getBigDecimal("iteration_agent_budget_usd"),
                                        row.getInt("review_minutes_per_work_item"),
                                        row.getBigDecimal("cost_per_work_item_usd")))
                        .withAutomaticMerge(row.getObject("automatic_merge_tier") == null
                                ? null
                                : new AutomaticMerge(
                                        row.getInt("automatic_merge_tier"), row.getInt("automatic_merge_share"))),
                row.getInt("revision"),
                row.getString("next_workflow_name") == null
                        ? null
                        : new NextWorkflow(
                                new WorkflowRef(
                                        row.getString("next_workflow_name"), row.getString("next_workflow_version")),
                                row.getString("next_workflow_by")));
    }

    private Set<String> names(String column, String table, String key) {
        return Set.copyOf(jdbc.sql("select %s from project_workflow.%s where project_key = ?".formatted(column, table))
                .param(key)
                .query(String.class)
                .list());
    }
}
