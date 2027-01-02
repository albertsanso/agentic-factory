package dev.asf.orchestrator.core.application.composeinstructions;

import dev.asf.orchestrator.core.domain.model.BrokenBuild;
import dev.asf.orchestrator.core.domain.model.ProductionIncident;
import dev.asf.orchestrator.core.domain.model.Clarification;
import dev.asf.orchestrator.core.domain.model.IntentSpecification;
import dev.asf.orchestrator.core.domain.model.ReviewedPullRequest;
import dev.asf.orchestrator.core.domain.model.TaskAssignment;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the instructions of a run: the description of the work item, its specification if it has one, the task of the run if it has one, and the
 * clarifications, oldest first.
 */
public class ComposeInstructionsQuery extends DomainQuery {

    private final String description;
    private final List<Clarification> clarifications;

    private final ReviewedPullRequest review;
    private final IntentSpecification specification;
    private final TaskAssignment task;
    private final BrokenBuild build;
    private final ProductionIncident incident;

    public ComposeInstructionsQuery(String description, List<Clarification> clarifications) {
        this(description, clarifications, null);
    }

    public ComposeInstructionsQuery(
            String description, List<Clarification> clarifications, ReviewedPullRequest review) {
        this(description, clarifications, review, null);
    }

    public ComposeInstructionsQuery(
            String description,
            List<Clarification> clarifications,
            ReviewedPullRequest review,
            IntentSpecification specification) {
        this(description, clarifications, review, specification, null);
    }

    public ComposeInstructionsQuery(
            String description,
            List<Clarification> clarifications,
            ReviewedPullRequest review,
            IntentSpecification specification,
            TaskAssignment task) {
        this(description, clarifications, review, specification, task, null);
    }

    public ComposeInstructionsQuery(
            String description,
            List<Clarification> clarifications,
            ReviewedPullRequest review,
            IntentSpecification specification,
            TaskAssignment task,
            BrokenBuild build) {
        this(description, clarifications, review, specification, task, build, null);
    }

    public ComposeInstructionsQuery(
            String description,
            List<Clarification> clarifications,
            ReviewedPullRequest review,
            IntentSpecification specification,
            TaskAssignment task,
            BrokenBuild build,
            ProductionIncident incident) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.incident = incident;
        this.build = build;
        this.description = description;
        this.clarifications = List.copyOf(clarifications);
        this.review = review;
        this.specification = specification;
        this.task = task;
    }

    /** Null for work that analyses no incident. */
    public ProductionIncident incident() {
        return incident;
    }

    /** Null for work that diagnoses no build. */
    public BrokenBuild build() {
        return build;
    }

    /** Null for work that changes something. */
    public ReviewedPullRequest review() {
        return review;
    }

    /** Null if no specification was written. */
    public IntentSpecification specification() {
        return specification;
    }

    /** Null for a run that works on the whole. */
    public TaskAssignment task() {
        return task;
    }

    public String description() {
        return description;
    }

    public List<Clarification> clarifications() {
        return clarifications;
    }
}
