package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The definitions that the folders of this process declare, all of them valid. A work item that runs a role for
 * the first time gets the highest version of that role among them. {@link AgentDefinitionCheck} says what is valid.
 */
public class AgentCatalogue {

    private final List<AgentVersion> versions;

    /**
     * @param pricedModels the models that have a price
     * @throws InvalidAgentException for the first definition that cannot be published
     */
    public AgentCatalogue(List<DeclaredAgent> declared, Set<String> pricedModels) {
        this(declared, pricedModels, Set.of());
    }

    /** As the other one, with the configured tools of external servers. */
    public AgentCatalogue(List<DeclaredAgent> declared, Set<String> pricedModels, Set<String> externalTools) {
        var check = new AgentDefinitionCheck(pricedModels, externalTools);
        this.versions = declared.stream().map(check::version).toList();
    }

    public List<AgentVersion> versions() {
        return versions;
    }

    public Set<String> roles() {
        return versions.stream().map(AgentVersion::role).collect(Collectors.toUnmodifiableSet());
    }

    public Optional<AgentVersionNumber> highest(String role) {
        return versions.stream()
                .filter(version -> version.role().equals(role))
                .map(AgentVersion::number)
                .max(AgentVersionNumber::compareTo);
    }

    /** The roles whose highest version collects what the agent changes in its sandbox. */
    public Set<String> rolesThatKeepChanges() {
        return roles().stream()
                .filter(role -> versions.stream()
                        .filter(version -> version.role().equals(role))
                        .max(java.util.Comparator.comparing(AgentVersion::number))
                        .orElseThrow()
                        .changes() == ChangePolicy.COLLECT)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which every version writes a specification and has its changes discarded. */
    public Set<String> rolesThatSpecify() {
        return roles().stream()
                .filter(role -> ofRole(role).allMatch(AgentCatalogue::specifies))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which some version writes a specification, but which are not {@link #rolesThatSpecify}. */
    public Set<String> rolesThatSometimesSpecify() {
        var always = rolesThatSpecify();
        return roles().stream()
                .filter(role -> !always.contains(role))
                .filter(role -> ofRole(role).anyMatch(AgentCatalogue::writesSpecification))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which every version writes a plan. */
    public Set<String> rolesThatPlan() {
        return roles().stream()
                .filter(role -> ofRole(role).allMatch(AgentCatalogue::writesPlan))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which some version writes a plan, but which are not {@link #rolesThatPlan}. */
    public Set<String> rolesThatSometimesPlan() {
        var always = rolesThatPlan();
        return roles().stream()
                .filter(role -> !always.contains(role))
                .filter(role -> ofRole(role).anyMatch(AgentCatalogue::writesPlan))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which every version writes a diagnosis. */
    public Set<String> rolesThatDiagnose() {
        return roles().stream()
                .filter(role -> ofRole(role)
                        .allMatch(version -> version.produces().type().equals(ArtifactNames.DIAGNOSIS)))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The roles of which every version writes an incident report. */
    public Set<String> rolesThatInvestigate() {
        return roles().stream()
                .filter(role -> ofRole(role)
                        .allMatch(version -> version.produces().type().equals(ArtifactNames.INCIDENT_REPORT)))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static boolean writesPlan(AgentVersion version) {
        return version.produces().type().equals(ArtifactNames.PLAN);
    }

    private Stream<AgentVersion> ofRole(String role) {
        return versions.stream().filter(version -> version.role().equals(role));
    }

    private static boolean specifies(AgentVersion version) {
        return writesSpecification(version) && version.changes() == ChangePolicy.DISCARD;
    }

    private static boolean writesSpecification(AgentVersion version) {
        return version.produces().type().equals(ArtifactNames.SPECIFICATION);
    }
}
