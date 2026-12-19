package dev.asf.workmanagement.persistence.workitem;

import dev.asf.workmanagement.core.domain.model.Clarification;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** Row of {@code work_management.work_item_clarification}. */
@Embeddable
class ClarificationJPA {

    @Column(name = "stage", nullable = false)
    String stage;

    @Column(name = "question", nullable = false)
    String question;

    @Column(name = "answer", nullable = false)
    String answer;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    Clarification.Kind kind;
}
