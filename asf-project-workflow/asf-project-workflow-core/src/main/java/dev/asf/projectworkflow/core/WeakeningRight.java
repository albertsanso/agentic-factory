package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.port.People;
import java.util.Optional;

/** Who may make a change that can weaken a project: a person who also decides about policies. */
public final class WeakeningRight {

    /** Fixed, as for the activation of a policy: a setting for it would be a way around it. */
    private static final String SECURITY = "security";

    private WeakeningRight() {}

    /**
     * Why {@code actor} may not do what {@code weakening} says, or empty if they may. It goes by the user
     * configuration, not by the project: nobody gives themselves this right.
     */
    public static Optional<ProjectRefusal> refusal(People people, String actor, String weakening) {
        return people.find(actor).filter(person -> person.approverRoles().contains(SECURITY)).isPresent()
                ? Optional.empty()
                : Optional.of(new ProjectRefusal(
                        ProjectRefusal.Reason.NEEDS_SECURITY,
                        "%s needs an operator who also has the approver role '%s'".formatted(weakening, SECURITY)));
    }
}
