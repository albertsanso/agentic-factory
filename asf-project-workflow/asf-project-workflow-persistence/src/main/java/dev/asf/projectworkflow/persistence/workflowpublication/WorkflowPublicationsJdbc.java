package dev.asf.projectworkflow.persistence.workflowpublication;

import dev.asf.platform.messaging.Outbox;
import dev.asf.projectworkflow.api.ProjectSettingChange;
import dev.asf.projectworkflow.api.WorkflowVersionPublished;
import dev.asf.projectworkflow.api.WorkflowVersionRetired;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference.SettingChange;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublications;
import java.sql.Timestamp;
import java.util.List;
import java.util.function.Function;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Publishing and retiring, each as one transaction that the repositories of definitions and projects join. */
@Repository
public class WorkflowPublicationsJdbc implements WorkflowPublications {

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final WorkflowDefinitionRepository definitions;
    private final ProjectRepository projects;
    private final TransactionTemplate transactions;

    WorkflowPublicationsJdbc(
            JdbcClient jdbc,
            Outbox outbox,
            WorkflowDefinitionRepository definitions,
            ProjectRepository projects,
            PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.definitions = definitions;
        this.projects = projects;
        this.transactions = new TransactionTemplate(transactions);
    }

    @Override
    public Outcome publish(
            WorkflowDefinition definition,
            WorkflowPublication publication,
            int draftRevision,
            List<Project> moved) {
        try {
            return transactions.execute(status -> {
                definitions.add(List.of(definition));
                insert(publication);
                var saved = save(moved);
                if (saved != Outcome.STORED) {
                    status.setRollbackOnly();
                    return saved;
                }
                var removed = jdbc.sql("delete from project_workflow.workflow_draft where name = ? and revision = ?")
                        .params(definition.ref().name(), draftRevision)
                        .update();
                if (removed == 0) {
                    status.setRollbackOnly();
                    return Outcome.DRAFT_CHANGED;
                }
                outbox.append(new WorkflowVersionPublished(
                        publication.ref().toString(),
                        publication.base().toString(),
                        publication.difference().changes().stream()
                                .map(change -> new ProjectSettingChange(change.setting(), change.from(), change.to()))
                                .toList(),
                        !publication.difference().lessControl().isEmpty(),
                        moved.stream().map(project -> project.key().value()).toList(),
                        publication.publishedBy()));
                return Outcome.STORED;
            });
        } catch (DataIntegrityViolationException e) {
            var taken = definitions.find(definition.ref()).isPresent();
            if (taken) {
                return Outcome.VERSION_TAKEN;
            }
            throw e;
        }
    }

    @Override
    public Outcome retire(WorkflowPublication retired, List<Project> released) {
        return transactions.execute(status -> {
            var changed = jdbc.sql("""
                            update project_workflow.workflow_publication
                            set retired_by = ?, retired_at = ?, retire_reason = ?
                            where name = ? and version = ? and retired_by is null""")
                    .params(
                            retired.retiredBy(),
                            Timestamp.from(retired.retiredAt()),
                            retired.retireReason(),
                            retired.ref().name(),
                            retired.ref().version())
                    .update();
            var saved = save(released);
            if (saved != Outcome.STORED) {
                status.setRollbackOnly();
                return saved;
            }
            // Somebody else retired it at the same moment: theirs is recorded.
            if (changed > 0) {
                outbox.append(new WorkflowVersionRetired(retired.ref().toString(), retired.retiredBy()));
            }
            return Outcome.STORED;
        });
    }

    private Outcome save(List<Project> changed) {
        for (var project : changed) {
            if (projects.update(project) != ProjectRepository.Saved.SAVED) {
                return Outcome.PROJECT_CHANGED;
            }
        }
        return Outcome.STORED;
    }

    private void insert(WorkflowPublication publication) {
        var changes = publication.difference().changes();
        jdbc.sql("""
                        insert into project_workflow.workflow_publication
                            (name, version, base_name, base_version, title, use_text, published_by, published_at,
                             reason, changed_settings, changed_from, changed_to, less_control)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(
                        publication.ref().name(),
                        publication.ref().version(),
                        publication.base().name(),
                        publication.base().version(),
                        publication.title(),
                        publication.use(),
                        publication.publishedBy(),
                        Timestamp.from(publication.publishedAt()),
                        publication.reason(),
                        texts(changes, SettingChange::setting),
                        texts(changes, SettingChange::from),
                        texts(changes, SettingChange::to),
                        publication.difference().lessControl().toArray(String[]::new))
                .update();
    }

    private static String[] texts(List<SettingChange> changes, Function<SettingChange, String> value) {
        return changes.stream().map(value).toArray(String[]::new);
    }
}
