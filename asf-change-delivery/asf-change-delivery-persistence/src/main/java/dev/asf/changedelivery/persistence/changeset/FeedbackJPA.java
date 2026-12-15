package dev.asf.changedelivery.persistence.changeset;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code change_delivery.feedback}. */
@Embeddable
class FeedbackJPA {

    @Column(name = "feedback_id", nullable = false)
    UUID feedbackId;

    @Column(name = "kinds", nullable = false)
    String kinds;

    @Column(name = "returned_at", nullable = false)
    Instant returnedAt;

    @Column(name = "text", nullable = false)
    String text;

    @Column(name = "counts_as_round", nullable = false)
    boolean countsAsRound;
}
