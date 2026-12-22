package dev.asf.orchestrator.core.application.composeinstructions;

import dev.asf.orchestrator.core.domain.model.Clarification;
import dev.asf.orchestrator.core.domain.model.ReviewedPullRequest;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the instructions of a run: the description of the work item, followed by the clarifications,
 * oldest first.
 */
public class ComposeInstructionsQuery extends DomainQuery {

    private final String description;
    private final List<Clarification> clarifications;

    private final ReviewedPullRequest review;

    public ComposeInstructionsQuery(String description, List<Clarification> clarifications) {
        this(description, clarifications, null);
    }

    public ComposeInstructionsQuery(
            String description, List<Clarification> clarifications, ReviewedPullRequest review) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.description = description;
        this.clarifications = List.copyOf(clarifications);
        this.review = review;
    }

    /** Null for work that changes something. */
    public ReviewedPullRequest review() {
        return review;
    }

    public String description() {
        return description;
    }

    public List<Clarification> clarifications() {
        return clarifications;
    }
}
