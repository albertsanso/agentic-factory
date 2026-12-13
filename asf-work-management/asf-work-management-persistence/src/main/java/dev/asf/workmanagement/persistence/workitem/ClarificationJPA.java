package dev.asf.workmanagement.persistence.workitem;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Row of {@code work_management.work_item_clarification}. */
@Embeddable
class ClarificationJPA {

    @Column(name = "stage", nullable = false)
    String stage;

    @Column(name = "question", nullable = false)
    String question;

    @Column(name = "answer", nullable = false)
    String answer;
}
