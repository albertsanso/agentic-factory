package dev.asf.projectworkflow.core.application;

import static dev.asf.projectworkflow.core.ProjectFixtures.PAYMENTS;
import static dev.asf.projectworkflow.core.ProjectFixtures.SIMPLE;
import static dev.asf.projectworkflow.core.ProjectFixtures.settings;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.AgentRoles;
import dev.asf.projectworkflow.core.DeclaredWorkflow;
import dev.asf.projectworkflow.core.ProjectAccess;
import dev.asf.projectworkflow.core.ProjectAccessPolicy;
import dev.asf.projectworkflow.core.ProjectFixtures.InMemoryPeople;
import dev.asf.projectworkflow.core.ProjectFixtures.InMemoryProjects;
import dev.asf.projectworkflow.core.ProjectOutline;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.application.findapproverroles.FindApproverRolesQuery;
import dev.asf.projectworkflow.core.application.findapproverroles.FindApproverRolesQueryHandler;
import dev.asf.projectworkflow.core.application.findprojectaccess.FindProjectAccessQuery;
import dev.asf.projectworkflow.core.application.findprojectaccess.FindProjectAccessQueryHandler;
import dev.asf.projectworkflow.core.application.findprojectofrepository.FindProjectOfRepositoryQuery;
import dev.asf.projectworkflow.core.application.findprojectofrepository.FindProjectOfRepositoryQueryHandler;
import dev.asf.projectworkflow.core.application.findprojectoutline.FindProjectOutlineQuery;
import dev.asf.projectworkflow.core.application.findprojectoutline.FindProjectOutlineQueryHandler;
import dev.asf.projectworkflow.core.application.findriskclassesinuse.FindRiskClassesInUseQuery;
import dev.asf.projectworkflow.core.application.findriskclassesinuse.FindRiskClassesInUseQueryHandler;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkKind;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What other contexts are told about projects. */
class ProjectQueriesTest {

    private final InMemoryProjects projects = new InMemoryProjects();
    private final InMemoryPeople people = new InMemoryPeople();
    private final ProjectAccessPolicy access = new ProjectAccessPolicy(projects, people);
    private final WorkflowCatalogue catalogue = new WorkflowCatalogue(
            List.of(new DeclaredWorkflow(
                    "simple.yaml", "simple", "2.1.0", List.of(new Stage("implement", "coder", null, null, null)))),
            new AgentRoles(Set.of("coder"), Set.of("coder")),
            Map.of(WorkKind.INTENT, "simple", WorkKind.REVIEW, "review", WorkKind.TESTS, "tests"),
            "here");

    @BeforeEach
    void setUp() {
        projects.add(Project.createNew(PAYMENTS, settings("api"), "olga"));
    }

    @Test
    void aRepositoryBelongsToTheProjectThatNamesItAndOtherwiseToTheDefaultOne() {
        assertEquals(PAYMENTS, ofRepository("api").key());
        assertEquals(SIMPLE, ofRepository("api").workflow());

        var other = ofRepository("other");
        assertEquals(ProjectKey.DEFAULT, other.key());
        assertEquals(new WorkflowRef("simple", "2.1.0"), other.workflow());
        assertNull(other.riskClass());
        assertNull(other.budget().workItemUsd());
    }

    @Test
    void findsProjectsByKeyAndAlsoTheDefaultOne() {
        var handler = new FindProjectOutlineQueryHandler(projects, catalogue, new InMemoryWorkflowDefinitions());
        assertEquals("high", handler.handle(new FindProjectOutlineQuery(PAYMENTS)).getResponse().riskClass());
        assertTrue(handler.handle(new FindProjectOutlineQuery(ProjectKey.DEFAULT)).isSuccess());
        assertFalse(handler.handle(new FindProjectOutlineQuery(new ProjectKey("nothing"))).isSuccess());
    }

    @Test
    void requestersSeeTheirProjectsAndTheDefaultOne() {
        assertEquals(new ProjectAccess(false, Set.of(PAYMENTS, ProjectKey.DEFAULT)), accessOf("ann"));
        assertEquals(new ProjectAccess(false, Set.of(ProjectKey.DEFAULT)), accessOf("carol"));
        assertTrue(accessOf("olga").every());
        assertTrue(accessOf("adam").every());
    }

    @Test
    void aRemovedUserSeesNothingAndApprovesNothing() {
        people.people.removeIf(person -> person.name().equals("bob"));

        assertEquals(ProjectAccess.NONE, accessOf("bob"));
        assertFalse(accessOf("bob").allows(ProjectKey.DEFAULT));
        assertEquals(Set.of(), rolesOf("bob", PAYMENTS));
    }

    @Test
    void anApproverRoleCountsWhereTheProjectAssignsIt() {
        // He has the role security too, and the project does not assign it.
        assertEquals(Set.of("code-owner"), rolesOf("bob", PAYMENTS));
        assertEquals(Set.of("code-owner", "security"), rolesOf("bob", ProjectKey.DEFAULT));
        assertEquals(Set.of(), rolesOf("carol", PAYMENTS));
        // An operator sees every project and approves in none that does not name them.
        assertEquals(Set.of(), rolesOf("olga", PAYMENTS));
        assertEquals(Set.of(), rolesOf("bob", new ProjectKey("nothing")));
    }

    @Test
    void anAssignmentWithoutTheRoleCountsForNothing() {
        people.people.removeIf(person -> person.name().equals("bob"));
        people.people.add(new dev.asf.projectworkflow.core.domain.model.Person("bob", false, false, Set.of("security"), true));

        assertEquals(Set.of(), rolesOf("bob", PAYMENTS));
    }

    @Test
    void namesTheClassesThatProjectsHave() {
        assertEquals(
                Set.of("high"),
                new FindRiskClassesInUseQueryHandler(projects)
                        .handle(new FindRiskClassesInUseQuery())
                        .getResponse());
    }

    private ProjectOutline ofRepository(String repository) {
        return new FindProjectOfRepositoryQueryHandler(projects, catalogue, new InMemoryWorkflowDefinitions())
                .handle(new FindProjectOfRepositoryQuery(repository))
                .getResponse();
    }

    private ProjectAccess accessOf(String user) {
        return new FindProjectAccessQueryHandler(access).handle(new FindProjectAccessQuery(user)).getResponse();
    }

    private Set<String> rolesOf(String user, ProjectKey project) {
        return new FindApproverRolesQueryHandler(access)
                .handle(new FindApproverRolesQuery(user, project))
                .getResponse();
    }
}
