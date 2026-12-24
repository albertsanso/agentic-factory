package dev.asf.governance.core.application.assessrisk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.governance.core.PathRulesEngine;
import dev.asf.governance.core.Policies;
import dev.asf.governance.core.RiskAssessor;
import dev.asf.governance.core.application.FakeProjects;
import dev.asf.governance.core.application.InMemoryAssessments;
import dev.asf.governance.core.application.InMemoryPolicies;
import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AssessRiskCommandHandlerTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));
    private static final RunId FIRST = new RunId(new UUID(0, 2));
    private static final RunId SECOND = new RunId(new UUID(0, 3));
    private static final CodeChange CHANGE = new CodeChange(
            "base",
            Patch.of("diff --git a/App.java b/App.java\nnew file mode 100644\nindex 0000000..e69de29\n".getBytes()));

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC);
    private final InMemoryPolicies policies = new InMemoryPolicies();
    private final InMemoryAssessments assessments = new InMemoryAssessments();
    private final FakeProjects projects = new FakeProjects();
    private String project = "default";
    private Optional<RiskClaim> claim = Optional.empty();

    @Test
    void followsTheVersionThatIsActiveAndKeepsItForARunThatHasOne() {
        policies.add(
                List.of(Policies.valid("1.0.0"), Policies.withDefault(Policies.valid("1.1.0"), 3)), clock.instant());
        policies.add(PolicyActivation.initial(PolicyVersion.parse("1.0.0"), clock.instant()));

        var first = assess(FIRST);
        assertEquals("1.0.0", first.policyVersion().toString());
        assertEquals(List.of("code-owner"), first.requiredRoles());

        policies.add(policies.latestActivation()
                .orElseThrow()
                .followedBy(PolicyVersion.parse("1.1.0"), "guard", "Stricter", clock.instant()));

        assertEquals(first, assess(FIRST));
        var second = assess(SECOND);
        assertEquals("1.1.0", second.policyVersion().toString());
        assertEquals(new RiskTier(3), second.tier());
        assertEquals(List.of("code-owner", "security"), second.requiredRoles());
    }

    @Test
    void theRolesFollowTheTierThatAnAgentRaised() {
        policies.add(List.of(Policies.valid("1.0.0")), clock.instant());
        policies.add(PolicyActivation.initial(PolicyVersion.parse("1.0.0"), clock.instant()));
        claim = Optional.of(new RiskClaim(new RiskTier(3), "It decides who may log in"));

        assertEquals(List.of("code-owner", "security"), assess(FIRST).requiredRoles());
    }

    @Test
    void followsTheClassAndTheApprovalsOfTheProjectAndKeepsTheClass() {
        var strict = Policies.withClasses(Policies.valid("1.0.0"), Policies.riskClass("high", "security", 2));
        policies.add(List.of(strict), clock.instant());
        policies.add(PolicyActivation.initial(strict.version(), clock.instant()));
        project = "shop";
        projects.add("shop", "high", null, null, Map.of("legal", new RiskTier(2)));

        var first = assess(FIRST);

        assertEquals("high", first.riskClass());
        assertEquals(List.of("code-owner", "legal", "security"), first.requiredRoles());

        // Another class from now on: the next assessment follows it, and the first one stays.
        projects.add("shop", "missing", null, null, Map.of());
        assertEquals(first, assess(FIRST));
        assertThrows(IllegalStateException.class, () -> assess(SECOND));
        assertEquals(Optional.empty(), assessments.find(SECOND));
        project = "default";
        assertEquals(List.of("code-owner"), assess(SECOND).requiredRoles());
    }

    @Test
    void failsWithoutAnActiveVersionAndStoresNothing() {
        assertThrows(IllegalStateException.class, () -> assess(FIRST));

        assertEquals(Optional.empty(), assessments.find(FIRST));
    }

    private WorkItemApi workItems() {
        return (WorkItemApi) Proxy.newProxyInstance(
                WorkItemApi.class.getClassLoader(), new Class<?>[] {WorkItemApi.class}, (_, method, _) -> {
                    if (!method.getName().equals("find")) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    return Optional.of(new WorkItemView(
                            ID, "demo", project, "Do it", WorkItemStatus.IN_PROGRESS, "test", null, List.of(), 0,
                            new WorkflowRef("simple", "1.0.0"), "requester", false));
                });
    }

    private RiskAssessment assess(RunId run) {
        StageResults results = new StageResults() {
            @Override
            public Results of(WorkItemId workItem) {
                return new Results(Optional.of(CHANGE), List.of(), claim);
            }

            @Override
            public List<Specification> specifications(WorkItemId workItem) {
                return List.of();
            }
        };
        return (RiskAssessment) new AssessRiskCommandHandler(
                        assessments, results, policies, new RiskAssessor(new PathRulesEngine()), workItems(), projects, clock)
                .handle(new AssessRiskCommand(ID, run))
                .getResponse();
    }
}
