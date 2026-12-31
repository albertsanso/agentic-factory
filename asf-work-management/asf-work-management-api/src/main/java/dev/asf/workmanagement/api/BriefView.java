package dev.asf.workmanagement.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The brief of the campaign that a work item belongs to, as {@code approvedBy} approved it by starting the campaign.
 * With {@code fromBrief} it takes the place of the specification of the work item; without, that specification has to
 * keep its criteria. {@code sha256} names the brief.
 */
public record BriefView(
        UUID campaign,
        boolean fromBrief,
        String title,
        String instructions,
        List<Criterion> criteria,
        String sha256,
        String approvedBy,
        Instant approvedAt) {

    public record Criterion(String id, String text) {}

    public BriefView {
        criteria = List.copyOf(criteria);
    }
}
