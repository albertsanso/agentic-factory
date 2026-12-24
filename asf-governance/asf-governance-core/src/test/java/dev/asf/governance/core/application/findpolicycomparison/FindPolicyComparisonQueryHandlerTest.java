package dev.asf.governance.core.application.findpolicycomparison;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.core.PathRulesEngine;
import dev.asf.governance.core.Policies;
import dev.asf.governance.core.PolicyComparer;
import dev.asf.governance.core.PolicyComparison;
import dev.asf.governance.core.PolicyComparison.Result;
import dev.asf.governance.core.RiskAssessor;
import dev.asf.governance.core.application.FakeProjects;
import dev.asf.governance.core.application.InMemoryAssessments;
import dev.asf.governance.core.application.InMemoryPolicies;
import dev.asf.governance.core.domain.model.AssessedFile;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.model.RiskReason;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.ProjectAccess;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.junit.jupiter.api.Test;

class FindPolicyComparisonQueryHandlerTest {

    private static final Instant T = Instant.parse("2026-12-23T10:00:00Z");
    private static final Policy ACTIVE = Policies.valid("1.0.0");
    private static final Policy NEXT = Policies.valid("1.1.0");

    private final InMemoryPolicies policies = new InMemoryPolicies();
    private final InMemoryAssessments assessments = new InMemoryAssessments();
    private final FakeProjects projects = new FakeProjects();
    /** Of the user who asks, whatever projects assign. */
    private Set<String> roles = Set.of();
    private String riskClass;
    private int count;

    @Test
    void marksALowerTierAsWeakerForExamplesAndWorkItems() {
        var item = assessed(List.of(), "App.java");
        assessed(List.of(), "README.md");

        var comparison = compare(Policies.withDefault(NEXT, 1));

        assertEquals("1.0.0", comparison.active().toString());
        assertEquals("1.1.0", comparison.compared().toString());
        assertEquals(2, comparison.workItems());
        assertEquals(1, comparison.workItemDifferences().size());
        var difference = comparison.workItemDifferences().getFirst();
        assertEquals(item, difference.workItemId());
        assertTrue(difference.difference().weaker());
        assertEquals(result(2, "code-owner"), difference.difference().active());
        assertEquals(result(1), difference.difference().compared());
        // The example of each version, which both have.
        assertEquals(2, comparison.examples());
        assertEquals(
                List.of("1.0.0", "1.1.0"),
                comparison.exampleDifferences().stream().map(e -> e.of().toString()).toList());
    }

    @Test
    void marksAMissingRoleAsWeakerAlsoAtAHigherTierOrWithAnotherRole() {
        assessed(List.of(), "App.java");

        var fewer = compare(Policies.withApprovals(NEXT, "security", 3));
        assertTrue(fewer.workItemDifferences().getFirst().difference().weaker());
        assertEquals(result(2), fewer.workItemDifferences().getFirst().difference().compared());

        var other = compare(Policies.withApprovals(Policies.withDefault(NEXT, 3), "security", 3));
        assertTrue(other.workItemDifferences().getFirst().difference().weaker());
        assertEquals(result(3, "security"), other.workItemDifferences().getFirst().difference().compared());
    }

    @Test
    void aStricterResultIsADifferenceAndNotWeaker() {
        assessed(List.of(), "App.java");

        var comparison = compare(Policies.withDefault(NEXT, 3));

        assertFalse(comparison.workItemDifferences().getFirst().difference().weaker());
        assertFalse(comparison.exampleDifferences().getFirst().difference().weaker());
    }

    @Test
    void withoutADifferenceItSaysHowMuchWasCompared() {
        assessed(List.of(), "App.java");
        assessed(List.of(), "Dockerfile");

        var comparison = compare(NEXT);

        assertEquals(2, comparison.workItems());
        assertEquals(2, comparison.examples());
        assertTrue(comparison.workItemDifferences().isEmpty());
        assertTrue(comparison.exampleDifferences().isEmpty());
    }

    @Test
    void theActiveVersionComparedWithItselfHasItsExamplesOnce() {
        policies.add(List.of(ACTIVE), T);
        policies.add(PolicyActivation.initial(ACTIVE.version(), T));

        assertEquals(1, find("1.0.0").getResponse().examples());
    }

    @Test
    void aChangeThatCouldNotBeReadIsOfTheHighestTierUnderBoth() {
        assessed(List.of(new RiskReason(RiskReason.UNREADABLE_CHANGE, RiskTier.HIGHEST, List.of(), null)));

        assertTrue(compare(Policies.withDefault(NEXT, 0)).workItemDifferences().isEmpty());

        var roles = compare(Policies.withApprovals(NEXT, "security", 3)).workItemDifferences();
        assertEquals(result(3, "code-owner", "security"), roles.getFirst().difference().active());
        assertEquals(result(3, "security"), roles.getFirst().difference().compared());
    }

    @Test
    void leavesOutWhatAnAgentRaisedOnBothSidesAndSaysSo() {
        assessed(
                List.of(new RiskReason(RiskReason.AGENT, RiskTier.HIGHEST, List.of(), "It decides who may log in")),
                "App.java");

        var comparison = compare(Policies.withDefault(NEXT, 1));

        assertEquals(1, comparison.raisedByAgents());
        var difference = comparison.workItemDifferences().getFirst();
        assertTrue(difference.raisedByAgent());
        assertEquals(result(2, "code-owner"), difference.difference().active());
        assertEquals(result(1), difference.difference().compared());
        assertEquals(1, compare(NEXT).raisedByAgents());
    }

    @Test
    void failsForAnUnknownVersionAndChangesNothing() {
        compare(NEXT);
        policies.events.clear();

        assertFalse(find("9.9.9").isSuccess());
        assertFalse(find("latest").isSuccess());
        assertTrue(find("1.1.0").isSuccess());

        assertEquals("1.0.0", policies.active().orElseThrow().version().toString());
        assertEquals(1, policies.activations().size());
        assertTrue(policies.events.isEmpty());
    }

    @Test
    void judgesEachWorkItemByTheClassThatItsAssessmentHad() {
        riskClass = "high";
        var strict = assessed(List.of(), "App.java");
        riskClass = null;
        assessed(List.of(), "App.java");

        var comparison = compare(Policies.withClasses(NEXT, Policies.riskClass("high", "security", 2)));

        assertEquals(1, comparison.differingWorkItems());
        var difference = comparison.workItemDifferences().getFirst();
        assertEquals(strict, difference.workItemId());
        assertEquals(result(2, "code-owner"), difference.difference().active());
        assertEquals(result(2, "code-owner", "security"), difference.difference().compared());
    }

    @Test
    void namesWorkItemsOnlyToThoseWhoSeeAllProjectsOrDecideAboutPolicies() {
        assessed(List.of(), "App.java");
        projects.access = new ProjectAccess(false, Set.of("default"));

        var counted = compare(Policies.withDefault(NEXT, 1));
        assertTrue(counted.workItemDifferences().isEmpty());
        assertEquals(1, counted.differingWorkItems());
        assertEquals(2, counted.exampleDifferences().size());

        roles = Set.of("code-owner");
        assertTrue(find("1.1.0").getResponse().workItemDifferences().isEmpty());
        roles = Set.of("security");
        assertEquals(1, find("1.1.0").getResponse().workItemDifferences().size());
    }

    private Approvers approvers() {
        return new Approvers() {
            @Override
            public Set<String> rolesOf(String user) {
                return roles;
            }

            @Override
            public Set<String> rolesOf(String user, WorkItemId workItem) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private PolicyComparison compare(Policy next) {
        policies.add(List.of(ACTIVE, next), T);
        if (policies.latestActivation().isEmpty()) {
            policies.add(PolicyActivation.initial(ACTIVE.version(), T));
        }
        return find(next.version().toString()).getResponse();
    }

    private DomainQueryResponse<PolicyComparison> find(String version) {
        var engine = new PathRulesEngine();
        return new FindPolicyComparisonQueryHandler(
                        policies, assessments, new PolicyComparer(engine, new RiskAssessor(engine)), projects, approvers())
                .handle(new FindPolicyComparisonQuery(version, "ann"));
    }

    private WorkItemId assessed(List<RiskReason> reasons, String... paths) {
        var id = new WorkItemId(new UUID(1, ++count));
        var files = List.of(paths).stream()
                .map(path -> new AssessedFile(path, false, false, true, 1, 0))
                .toList();
        assessments.insertIfAbsent(new RiskAssessment(
                new RunId(new UUID(2, count)),
                id,
                new Risk(new RiskTier(3), reasons, files),
                null,
                riskClass,
                List.of(),
                T.plusSeconds(count)));
        return id;
    }

    private static Result result(int tier, String... roles) {
        return new Result(new RiskTier(tier), List.of(roles));
    }
}
