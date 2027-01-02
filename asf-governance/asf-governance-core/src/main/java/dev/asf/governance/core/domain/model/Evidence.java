package dev.asf.governance.core.domain.model;

import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.quality.api.VerificationRecord;
import java.util.ArrayList;
import java.util.List;

/**
 * What a decision rests on, copied when the gate opens: the tier with its reasons, and checks that passed or
 * need attention. Later runs do not change it.
 */
public record Evidence(RiskTier tier, List<RiskReason> reasons, List<Item> items) {

    public enum Check {
        TIER,
        AGENT_RAISED_TIER,
        DELETED_FILE,
        BINARY_FILE,
        REPORT,
        /** A finding of a check that the factory ran. */
        FINDING,
        /** An acceptance criterion of the approved specification, with the tests that an agent says cover it. */
        CRITERION,
        /** The version of the specification that the gate is about. */
        SPECIFICATION,
        /** What the agent that wrote the specification decided without asking. */
        ASSUMPTION,
        /** What would be started on production, with every input. */
        ACTION
    }

    public enum Mark {
        PASSED,
        ATTENTION
    }

    /**
     * {@code subject} is the file or stage it is about, {@code agentRole} the agent whose words {@code detail}
     * are; either is null where there is none.
     */
    public record Item(Check check, Mark mark, String subject, String agentRole, String detail) {}

    public Evidence {
        reasons = List.copyOf(reasons);
        items = List.copyOf(items);
    }

    /**
     * {@code reports} holds the latest report of each stage, {@code verifications} the findings of the latest
     * verification of each. {@code specification} is the approved one, or null for work without any: its criteria
     * need attention unless a test covers them, and hold nothing.
     */
    public static Evidence of(
            Risk risk,
            List<StageOutput> reports,
            List<VerificationRecord> verifications,
            Specification specification) {
        var items = new ArrayList<Item>();
        var highest = risk.tier().equals(RiskTier.HIGHEST);
        items.add(new Item(Check.TIER, highest ? Mark.ATTENTION : Mark.PASSED, null, null, null));
        for (var reason : risk.reasons()) {
            if (reason.rule().equals(RiskReason.AGENT)) {
                items.add(new Item(Check.AGENT_RAISED_TIER, Mark.ATTENTION, null, null, reason.detail()));
            }
        }
        for (var file : risk.files()) {
            if (file.deleted()) {
                items.add(new Item(Check.DELETED_FILE, Mark.ATTENTION, file.path(), null, null));
            }
            if (file.binary()) {
                items.add(new Item(Check.BINARY_FILE, Mark.ATTENTION, file.path(), null, null));
            }
        }
        for (var report : reports) {
            var mark = report.defectsFound() ? Mark.ATTENTION : Mark.PASSED;
            items.add(new Item(Check.REPORT, mark, report.stage(), report.agentRole(), report.output()));
        }
        for (var verification : verifications) {
            for (var finding : verification.findings()) {
                var subject = finding.path().isEmpty()
                        ? verification.stage()
                        : finding.path() + (finding.line() > 0 ? ":" + finding.line() : "");
                var detail = "%s %s: %s".formatted(finding.severity().label(), finding.category(), finding.problem());
                if (finding.acceptedBy() != null) {
                    detail += " (accepted by %s: %s)".formatted(finding.acceptedBy(), finding.acceptanceReason());
                }
                items.add(new Item(Check.FINDING, Mark.ATTENTION, subject, null, detail));
            }
        }
        if (specification != null) {
            criteria(specification, items);
        }
        return new Evidence(risk.tier(), risk.reasons(), items);
    }

    /** What the requester decides on: the version, and what was assumed. There is no change yet to say more about. */
    public static Evidence of(Risk risk, Specification specification) {
        var items = new ArrayList<Item>();
        items.add(new Item(
                Check.SPECIFICATION,
                Mark.PASSED,
                specification.stage(),
                specification.agentRole(),
                "Version " + specification.number()));
        for (var assumption : specification.assumptions()) {
            items.add(new Item(Check.ASSUMPTION, Mark.ATTENTION, null, specification.agentRole(), assumption));
        }
        return new Evidence(risk.tier(), risk.reasons(), items);
    }

    private static void criteria(Specification specification, List<Item> items) {
        var coverage = specification.coverage();
        for (var criterion : specification.criteria()) {
            var covered = coverage == null
                    ? null
                    : coverage.criteria().stream()
                            .filter(entry -> entry.id().equals(criterion.id()))
                            .findFirst()
                            .orElse(null);
            var state = covered == null ? Specification.State.NOT_REPORTED : covered.state();
            var detail = switch (state) {
                case COVERED -> "Covered by " + String.join(", ", covered.tests());
                case NOT_COVERED -> covered.reason().isBlank() ? "Not covered" : "Not covered: " + covered.reason();
                case NOT_REPORTED -> "Not reported";
            };
            items.add(new Item(
                    Check.CRITERION,
                    state == Specification.State.COVERED ? Mark.PASSED : Mark.ATTENTION,
                    criterion.id(),
                    coverage == null ? null : coverage.agentRole(),
                    criterion.text() + "\n" + detail));
        }
    }
}
