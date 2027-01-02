package dev.asf.operations.core;

import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.UUID;

/** Who may act on an incident: a person with the approver role {@code on-call} in the project of its repository. */
public class OnCall {

    private static final String ON_CALL = "on-call";

    private final IncidentRepository incidents;
    private final Projects projects;

    public OnCall(IncidentRepository incidents, Projects projects) {
        this.incidents = incidents;
        this.projects = projects;
    }

    /** Whether the person has the role in the project; access to it is the caller's to check. */
    public static boolean is(Projects projects, String person, String project) {
        return projects.approverRolesOf(person, project).contains(ON_CALL);
    }

    /** The incident, or why this person may not act on it: without access it is one that does not exist. */
    public Check check(UUID id, String person) {
        var incident = incidents.find(id).orElse(null);
        var project = incident == null ? null : projects.ofRepository(incident.repository()).key();
        if (incident == null || !projects.accessOf(person).allows(project)) {
            return new Check(null, new IncidentRejection(
                    IncidentRejection.Kind.UNKNOWN, "There is no incident " + id));
        }
        if (!is(projects, person, project)) {
            return new Check(null, new IncidentRejection(
                    IncidentRejection.Kind.NOT_ALLOWED,
                    "Only a person with the approver role 'on-call' can act on an incident"));
        }
        return new Check(incident, null);
    }

    public record Check(Incident incident, IncidentRejection rejection) {}
}
