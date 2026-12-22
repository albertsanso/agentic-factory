package dev.asf.changedelivery.persistence.pullrequestreview;

import dev.asf.changedelivery.core.domain.model.FindingState;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** A row of a finding of a review. */
@Embeddable
class ReviewFindingJPA {

    @Column(name = "finding_id", nullable = false)
    int findingId;

    @Column(name = "agent_role", nullable = false)
    String agentRole;

    @Column(name = "severity", nullable = false)
    String severity;

    @Column(name = "category", nullable = false)
    String category;

    @Column(name = "path", nullable = false)
    String path;

    @Column(name = "line", nullable = false)
    int line;

    @Column(name = "problem", nullable = false)
    String problem;

    @Column(name = "consequence", nullable = false)
    String consequence;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false)
    FindingState state;
}
