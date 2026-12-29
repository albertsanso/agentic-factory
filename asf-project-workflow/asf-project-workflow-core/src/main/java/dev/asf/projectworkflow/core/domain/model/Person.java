package dev.asf.projectworkflow.core.domain.model;

import java.util.Set;

/**
 * A user of the factory. {@code everyProject} is true for those who work for the factory as a whole, {@code operator}
 * for those of them who set up projects, and {@code approverRoles} are the roles that a project may assign to them.
 * {@code canSign} is true for those with a password, without which nobody signs.
 */
public record Person(
        String name, boolean everyProject, boolean operator, Set<String> approverRoles, boolean canSign) {

    public Person {
        approverRoles = Set.copyOf(approverRoles);
    }
}
