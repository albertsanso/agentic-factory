package dev.asf.projectworkflow.core.domain.model;

import java.util.Collection;
import java.util.List;

/**
 * What a definition says about the iterations of the projects that follow it: whether they must work in iterations, and
 * which approver roles approve the scope of one and a change of that scope. The roles are in alphabetical order. With
 * {@code signature}, both approvals count only as signatures.
 */
public record IterationRules(
        boolean required, List<String> scopeApprovers, List<String> changeApprovers, boolean signature) {

    public IterationRules {
        scopeApprovers = sorted(scopeApprovers);
        changeApprovers = sorted(changeApprovers);
    }

    public IterationRules(boolean required, List<String> scopeApprovers, List<String> changeApprovers) {
        this(required, scopeApprovers, changeApprovers, false);
    }

    private static List<String> sorted(Collection<String> roles) {
        return roles.stream().distinct().sorted().toList();
    }
}
