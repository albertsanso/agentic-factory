package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;

/**
 * One cause of a tier: the name of a rule, or one of the causes below, with the files it concerns.
 * {@code detail} says more where there is more to say, and is otherwise null.
 */
public record RiskReason(String rule, RiskTier tier, List<String> files, String detail) {

    /** No rule matches these files. */
    public static final String DEFAULT = "default";

    public static final String LARGE_CHANGE = "large-change";
    public static final String NOT_AN_ORDINARY_FILE = "not-an-ordinary-file";
    public static final String UNREADABLE_CHANGE = "unreadable-change";

    /** An agent raised the tier; {@code detail} is its reason. */
    public static final String AGENT = "agent";

    public RiskReason {
        files = List.copyOf(files);
    }
}
