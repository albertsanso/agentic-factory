package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Every operation that a requester may call either is below one of the paths that {@link ProjectSeparation} covers, or
 * is named here with the reason why it reveals and changes nothing of a project that the requester is not in.
 * {@code FirstSliceTest.everyMappingHasARule} holds the operations of that list to those that exist.
 */
class SeparationTest {

    private static final Map<String, String> SEPARATE_OTHERWISE = Map.ofEntries(
            Map.entry("POST /intents", "refuses a repository of another project like an unknown one"),
            Map.entry("POST /intents/similar", "refuses like POST /intents, and leaves out work of other projects"),
            Map.entry("POST /pull-request-reviews", "refuses a repository of another project like an unknown one"),
            Map.entry("POST /test-generations", "refuses a repository of another project like an unknown one"),
            Map.entry("POST /deployments", "refuses a repository of another project like an unknown one"),
            Map.entry("POST /alerts", "is for monitors alone, which see nothing of any project"),
            Map.entry("GET /runbooks", "leaves out repositories of other projects"),
            Map.entry("POST /runbooks/{name}/{version}/approvals", "answers an outsider as for an unknown runbook"),
            Map.entry("POST /incidents/{id}/close", "answers an outsider as for an unknown incident"),
            Map.entry("POST /incidents/{id}/hotfix", "answers an outsider as for an unknown incident"),
            Map.entry("GET /incidents", "leaves out repositories of other projects"),
            Map.entry("GET /incidents/{id}", "answers an outsider as for an unknown incident"),
            Map.entry("GET /deployment-checks", "leaves out repositories of other projects"),
            Map.entry("GET /repositories", "leaves out those of other projects"),
            Map.entry("GET /work-items", "leaves out those of other projects"),
            Map.entry("GET /overview", "counts and names the work and iterations of the caller's projects only"),
            Map.entry("GET /delivery-figures", "rests on the caller's projects only"),
            Map.entry("GET /delivery-figures/work-items", "leaves out those of other projects"),
            Map.entry("GET /gates", "leaves out those of other projects"),
            Map.entry("GET /merge-samples", "leaves out those of other projects"),
            Map.entry("GET /automatic-merging", "is about the whole factory, and names no project"),
            Map.entry("POST /automatic-merging/stop", "is about the whole factory, and names no project"),
            Map.entry("POST /automatic-merging/resume", "is about the whole factory, and names no project"),
            Map.entry("GET /scope-approvals", "leaves out those of other projects"),
            Map.entry("GET /release-approvals", "leaves out those of other projects"),
            Map.entry("GET /session", "is about the caller"),
            Map.entry("POST /signatures", "confirms with the caller's own password, and names no project"),
            Map.entry("POST /build-diagnoses", "refuses a repository of another project like an unknown one"),
            Map.entry("GET /build-failures", "answers for a repository of another project as for an unknown one"),
            Map.entry("GET /agents", "agents serve all projects and name none"));

    /** Campaigns reach across projects: only operators and auditors, who see every project, may call these. */
    private static final Set<String> CAMPAIGNS = Set.of(
            "GET /campaigns", "GET /campaigns/{id}", "POST /campaigns", "PUT /campaigns/{id}", "PUT /campaigns/{id}/targets", "POST /campaigns/{id}/search", "POST /campaigns/{id}/start", "POST /campaigns/{id}/stop", "POST /campaigns/{id}/resume", "POST /campaigns/{id}/end", "POST /campaigns/{id}/leave-out");

    @Test
    void noCampaignOperationIsOpenToRequesters() {
        CAMPAIGNS.forEach(operation ->
                assertThat(FirstSliceTest.ALLOWED.get(operation)).as(operation).doesNotContain("requester"));
    }

    /** What the caller sees of projects themselves, and what every project can choose from. */
    private static final Map<String, String> PROJECTS = Map.of(
            "GET /projects", "leaves out other projects",
            "GET /projects/{key}", "answers for another project as for an unknown one",
            "GET /workflow-templates", "compares definitions and names no project");

    /** The policy concerns every project, and its content names none. */
    private static final Map<String, String> POLICY = Map.of(
            "GET /policies", "",
            "GET /policies/{version}", "",
            "GET /policies/{version}/comparison", "names work items only to those who see all, or decide on policies",
            "GET /policy-activations", "",
            "POST /policy-activations", "asks for the approver role security");

    /** Tools of external servers concern every project: their answers name servers and tools, and no project. */
    private static final Map<String, String> EXTERNAL_TOOLS = Map.of(
            "GET /external-tools", "names no repository and no work",
            "POST /external-tools/{name}/approvals", "asks for the approver role security",
            "POST /external-tools/{name}/withdrawals", "asks for the approver role security or an operator");

    @Test
    void everyOperationOfRequestersKeepsProjectsApart() {
        assertThat(uncovered(FirstSliceTest.ALLOWED)).isEmpty();
    }

    @Test
    void anOperationThatNobodyThoughtAboutIsFound() {
        var allowed = new java.util.HashMap<>(FirstSliceTest.ALLOWED);
        allowed.put("GET /statistics", Set.of("requester"));
        allowed.put("GET /work-items-export", Set.of("requester"));
        allowed.put("GET /work-items/{id}/notes", Set.of("requester"));
        allowed.put("GET /costs", Set.of("operator"));

        assertThat(uncovered(allowed)).containsExactly("GET /statistics", "GET /work-items-export");
    }

    @Test
    void theProjectItselfNeedsAReasonAndWhatIsBelowItNeedsNone() {
        assertThat(uncovered(Map.of(
                        "DELETE /projects/{key}", Set.of("requester"),
                        "GET /projects/{key}/requirements", Set.of("requester"))))
                .containsExactly("DELETE /projects/{key}");
    }

    @Test
    void nothingIsExcusedThatDoesNotExist() {
        assertThat(FirstSliceTest.ALLOWED.keySet()).containsAll(SEPARATE_OTHERWISE.keySet()).containsAll(POLICY.keySet())
                .containsAll(PROJECTS.keySet())
                .containsAll(EXTERNAL_TOOLS.keySet());
    }

    private static Set<String> uncovered(Map<String, Set<String>> operations) {
        var uncovered = new TreeSet<String>();
        operations.forEach((operation, callers) -> {
            var path = operation.substring(operation.indexOf(' ') + 1);
            if (callers.contains("requester")
                    && !below(ProjectSeparation.WORK_ITEMS, path)
                    && !below(ProjectSeparation.GATES, path)
                    && !path.startsWith(ProjectSeparation.PROJECTS + "/")
                    && !SEPARATE_OTHERWISE.containsKey(operation)
                    && !POLICY.containsKey(operation)
                    && !PROJECTS.containsKey(operation)
                    && !EXTERNAL_TOOLS.containsKey(operation)) {
                uncovered.add(operation);
            }
        });
        return uncovered;
    }

    private static boolean below(String covered, String path) {
        return path.equals(covered) || path.startsWith(covered + "/");
    }
}
