package dev.asf.projectworkflow.core.domain.model;

import java.util.Collection;
import java.util.List;

/**
 * What a definition says about the iterations of the projects that follow it: whether they must work in iterations, and
 * which approver roles approve the scope of one and a change of that scope. The roles are in alphabetical order.
 */
public record IterationRules(boolean required, List<String> scopeApprovers, List<String> changeApprovers) {

    public IterationRules {
        scopeApprovers = sorted(scopeApprovers);
        changeApprovers = sorted(changeApprovers);
    }

    private static List<String> sorted(Collection<String> roles) {
        return roles.stream().distinct().sorted().toList();
    }
}
