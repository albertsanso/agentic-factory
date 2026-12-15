package dev.asf.governance.core.domain.model;

import dev.asf.agentexecution.api.StageOutput;
import dev.asf.platform.kernel.RiskTier;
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
        REPORT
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

    /** {@code reports} holds the latest report of each stage. */
    public static Evidence of(Risk risk, List<StageOutput> reports) {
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
        return new Evidence(risk.tier(), risk.reasons(), items);
    }
}
