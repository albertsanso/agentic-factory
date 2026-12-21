package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.ChangedFile;
import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Objects;

/** A tier with the reasons for it and the files of the change. */
public record Risk(RiskTier tier, List<RiskReason> reasons, List<ChangedFile> files) {

    public Risk {
        Objects.requireNonNull(tier, "tier must not be null");
        reasons = List.copyOf(reasons);
        files = List.copyOf(files);
    }
}
