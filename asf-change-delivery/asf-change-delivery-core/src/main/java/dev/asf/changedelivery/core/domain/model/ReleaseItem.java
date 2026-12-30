package dev.asf.changedelivery.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/**
 * What is known of a work item of a release: why it was done, and how its criteria were tested. {@code requirement} is
 * null for work that people asked for by itself, and {@code urgentReason} unless the requester said that it could not
 * wait. The text of criteria and the names of tests are what agents wrote.
 */
public record ReleaseItem(
        WorkItemId workItemId,
        String title,
        Requirement requirement,
        String urgentReason,
        List<Criterion> criteria) {

    public ReleaseItem {
        criteria = List.copyOf(criteria);
    }

    public record Requirement(int number, int version, String title) {}

    /** {@code covered} says that the Tester named {@code tests} as passing. */
    public record Criterion(String id, String text, boolean covered, List<String> tests) {

        public Criterion {
            tests = List.copyOf(tests);
        }
    }
}
