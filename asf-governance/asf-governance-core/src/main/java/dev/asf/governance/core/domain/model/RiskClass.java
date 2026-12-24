package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * What a policy demands of the projects of one class besides what it demands of every change: approver roles with their
 * lowest tiers, a specification that its requester approved, and checks of the factory.
 */
public record RiskClass(
        String name, SortedMap<String, RiskTier> approvals, boolean specification, Set<QualityCheck> checks) {

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    public RiskClass(
            String name, Map<String, RiskTier> approvals, boolean specification, Set<QualityCheck> checks) {
        this(name, (SortedMap<String, RiskTier>) new TreeMap<>(approvals), specification, checks);
    }

    public RiskClass {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException(
                    "'%s' is not the name of a risk class in lower case, such as high".formatted(name));
        }
        approvals = Collections.unmodifiableSortedMap(new TreeMap<>(approvals));
        checks = Set.copyOf(checks);
    }
}
