package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Objects;

/** A tier with the reasons for it and the files of the change. */
public record Risk(RiskTier tier, List<RiskReason> reasons, List<AssessedFile> files) {

    public Risk {
        Objects.requireNonNull(tier, "tier must not be null");
        reasons = List.copyOf(reasons);
        files = List.copyOf(files);
    }

    /** Whether the change could not be read. A rule can have the same name, but its reason names files. */
    public boolean ofUnreadableChange() {
        return reasons.stream()
                .anyMatch(reason -> reason.rule().equals(RiskReason.UNREADABLE_CHANGE) && reason.files().isEmpty());
    }

    /** Whether an agent raised the tier above that of the rules. */
    public boolean raisedByAgent() {
        return reasons.stream()
                .anyMatch(reason -> reason.rule().equals(RiskReason.AGENT) && reason.files().isEmpty());
    }
}
