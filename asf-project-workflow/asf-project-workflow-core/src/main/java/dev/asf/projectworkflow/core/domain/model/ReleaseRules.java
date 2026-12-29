package dev.asf.projectworkflow.core.domain.model;

import java.util.List;

/**
 * What a definition says about releases of the projects that follow it: which approver roles sign one off, each by
 * another person, whether they sign with their password, and whether an audit pack is made. The roles are in
 * alphabetical order.
 */
public record ReleaseRules(List<String> approvers, boolean signature, boolean auditPack) {

    public ReleaseRules {
        approvers = approvers.stream().distinct().sorted().toList();
    }
}
