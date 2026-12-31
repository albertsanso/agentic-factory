package dev.asf.workmanagement.core.application.campaigns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.DeliveryStatus;
import dev.asf.changedelivery.api.PullRequestView;
import dev.asf.execution.api.SandboxApi;
import dev.asf.governance.api.ActivePolicy;
import dev.asf.governance.api.PolicyDemands;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.BriefRule;
import dev.asf.workmanagement.core.CampaignDetails;
import dev.asf.workmanagement.core.CampaignReader;
import dev.asf.workmanagement.core.CampaignRefusal;
import dev.asf.workmanagement.core.CampaignStates;
import dev.asf.workmanagement.core.ConfiguredRepositories;
import dev.asf.workmanagement.core.SearchAnswer;
import dev.asf.workmanagement.core.SearchTask;
import dev.asf.workmanagement.core.TargetState;
import dev.asf.workmanagement.core.application.advancecampaigns.AdvanceCampaignsCommand;
import dev.asf.workmanagement.core.application.advancecampaigns.AdvanceCampaignsCommandHandler;
import dev.asf.workmanagement.core.application.changecampaign.ChangeCampaignCommand;
import dev.asf.workmanagement.core.application.changecampaign.ChangeCampaignCommandHandler;
import dev.asf.workmanagement.core.application.choosecampaigntargets.ChooseCampaignTargetsCommand;
import dev.asf.workmanagement.core.application.choosecampaigntargets.ChooseCampaignTargetsCommandHandler;
import dev.asf.workmanagement.core.application.claimcampaignsearch.ClaimCampaignSearchCommand;
import dev.asf.workmanagement.core.application.claimcampaignsearch.ClaimCampaignSearchCommandHandler;
import dev.asf.workmanagement.core.application.createcampaign.CreateCampaignCommand;
import dev.asf.workmanagement.core.application.createcampaign.CreateCampaignCommandHandler;
import dev.asf.workmanagement.core.application.endcampaign.EndCampaignCommand;
import dev.asf.workmanagement.core.application.endcampaign.EndCampaignCommandHandler;
import dev.asf.workmanagement.core.application.leaveoutrepository.LeaveOutRepositoryCommand;
import dev.asf.workmanagement.core.application.leaveoutrepository.LeaveOutRepositoryCommandHandler;
import dev.asf.workmanagement.core.application.resumecampaign.ResumeCampaignCommand;
import dev.asf.workmanagement.core.application.resumecampaign.ResumeCampaignCommandHandler;
import dev.asf.workmanagement.core.application.startcampaign.StartCampaignCommand;
import dev.asf.workmanagement.core.application.startcampaign.StartCampaignCommandHandler;
import dev.asf.workmanagement.core.application.stopcampaign.StopCampaignCommand;
import dev.asf.workmanagement.core.application.stopcampaign.StopCampaignCommandHandler;
import dev.asf.workmanagement.core.application.storecampaignsearch.StoreCampaignSearchCommand;
import dev.asf.workmanagement.core.application.storecampaignsearch.StoreCampaignSearchCommandHandler;
import dev.asf.workmanagement.core.domain.model.ApprovedBrief;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import dev.asf.workmanagement.core.domain.model.CampaignStatus;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.SearchCriterion;
import dev.asf.workmanagement.core.domain.model.SearchMatch;
import dev.asf.workmanagement.core.domain.model.SearchState;
import dev.asf.workmanagement.core.domain.model.StopCause;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

/** The use cases of campaigns, over repositories, projects and work items that are kept in memory. */
class CampaignHandlersTest {

    private static final CampaignLimits LIMITS = new CampaignLimits(1, 10, 30);

    private final Map<UUID, Campaign> stored = new LinkedHashMap<>();
    private final Map<WorkItemId, WorkItem> workItems = new LinkedHashMap<>();
    private final Map<WorkItemId, Intent> intents = new HashMap<>();
    private final Map<WorkItemId, PullRequestView> pullRequests = new HashMap<>();
    private final Set<String> configured = new java.util.TreeSet<>(List.of("alpha", "beta", "gamma"));
    private final Set<String> delivering = new HashSet<>(configured);
    private final Map<String, String> projectOf = new HashMap<>(Map.of("alpha", "one", "beta", "one"));
    private final Map<String, String> riskClassOf = new HashMap<>();
    private final Map<String, WorkflowRef> workflowOf = new HashMap<>();
    private final Set<String> iterating = new HashSet<>();
    private BigDecimal cost = BigDecimal.ZERO;
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");

    private final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };

    private final CampaignRepository campaigns = new CampaignRepository() {
        @Override
        public <T> T locked(Supplier<T> work) {
            return work.get();
        }

        @Override
        public void save(Campaign campaign) {
            stored.put(campaign.id(), campaign);
        }

        @Override
        public Optional<Campaign> find(UUID id) {
            return Optional.ofNullable(stored.get(id));
        }

        @Override
        public List<Campaign> findAll() {
            return new ArrayList<>(stored.values()).reversed();
        }

        @Override
        public Optional<ApprovedBrief> findApproved(UUID campaign) {
            throw new UnsupportedOperationException();
        }
    };

    private final WorkItemRepository workItemRepository = new WorkItemRepository() {
        @Override
        public void create(Intent intent, WorkItem workItem) {
            assertNull(workItems.put(workItem.id(), workItem), "created twice");
            intents.put(workItem.id(), intent);
        }

        @Override
        public void create(Intent intent, WorkItem workItem, Runnable alongside) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<WorkItem> find(WorkItemId id) {
            return Optional.ofNullable(workItems.get(id));
        }

        @Override
        public Optional<String> findRequester(UUID intentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean update(WorkItemId id, Consumer<WorkItem> change) {
            change.accept(workItems.get(id));
            return true;
        }
    };

    private final ChangeDeliveryApi delivery = proxy(ChangeDeliveryApi.class, (name, arguments) -> switch (name) {
        case "delivers" -> delivering.contains((String) arguments[0]);
        case "find" -> Optional.ofNullable(pullRequests.get((WorkItemId) arguments[0]));
        default -> throw new UnsupportedOperationException(name);
    });

    private final SandboxApi sandboxes = proxy(SandboxApi.class, (_, _) -> List.copyOf(configured));

    @SuppressWarnings("unchecked")
    private final RunCosts costs = proxy(RunCosts.class, (_, arguments) -> {
        var ids = (java.util.Collection<WorkItemId>) arguments[0];
        var first = ids.iterator().next();
        return Map.of(first, new RunCosts.Cost(cost, true));
    });

    private final Projects projects = new Projects() {
        @Override
        public ProjectView ofRepository(String repository) {
            var key = projectOf.getOrDefault(repository, ProjectView.DEFAULT);
            return new ProjectView(
                    key, key, riskClassOf.get(key),
                    workflowOf.getOrDefault(key, new WorkflowRef("simple", "2.0.0")), null, null, Map.of(),
                    iterating.contains(key) ? new ProjectView.Iterations(true, 1, null, null, 1, null) : null);
        }

        @Override
        public Optional<ProjectView> find(String key) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ProjectAccess accessOf(String user) {
            return ProjectAccess.EVERY;
        }

        @Override
        public Set<String> approverRolesOf(String user, String project) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Set<String> riskClassesInUse() {
            throw new UnsupportedOperationException();
        }
    };

    private static CompiledWorkflow workflow(String version, boolean specifies, boolean signature) {
        var implement = new CompiledWorkflow.Stage("implement", "coder");
        var specify = new CompiledWorkflow.Stage(
                "specify", "analyst", null,
                new CompiledWorkflow.Gate("specify", Map.of("requester", new RiskTier(0)), signature), null);
        return new CompiledWorkflow(
                "simple", version, specifies ? List.of(specify, implement) : List.of(implement));
    }

    private final Workflows workflows = proxy(Workflows.class, (_, arguments) -> {
        var ref = (WorkflowRef) arguments[0];
        return Optional.of(switch (ref.version()) {
            case "2.0.0" -> workflow("2.0.0", true, false);
            case "signed" -> workflow("signed", true, true);
            default -> workflow(ref.version(), false, false);
        });
    });

    private final ActivePolicy policy = () -> new PolicyDemands(
            "1", Map.of(),
            List.of(new PolicyDemands.RiskClass("regulated", Map.of(), true, Set.of())), List.of());

    private final ConfiguredRepositories repositories = new ConfiguredRepositories(sandboxes, delivery);
    private final CampaignStates states = new CampaignStates(workItemRepository, delivery, projects, costs);
    private final BriefRule briefRule = new BriefRule(workflows, policy);
    private final CampaignReader reader = new CampaignReader(states, projects, briefRule);

    @Test
    void createsACampaignWithTheDefaultOfTheSearchAndListsWhatCannotBeChosen() {
        delivering.remove("gamma");

        var campaign = create();

        assertEquals(List.of("alpha", "beta", "gamma"), names(campaign));
        assertEquals(SearchState.UNKNOWN, campaign.repository("gamma").search().state());
        var refused = new ChooseCampaignTargetsCommandHandler(campaigns)
                .handle(new ChooseCampaignTargetsCommand(campaign.id(), 1, Set.of("gamma"), Set.of()));
        refused(refused, CampaignRefusal.Reason.INVALID, "does not deliver");
    }

    @Test
    void startsThePilotFirstWithItsBriefAndTheOthersWhenItIsMerged() {
        var campaign = started(Set.of("alpha", "gamma"), Set.of("alpha"));

        assertEquals(1, advance());
        assertEquals(0, advance());

        var pilot = workItem(campaign, "alpha");
        assertEquals("ops", intents.get(pilot.id()).requester());
        assertEquals("campaign", intents.get(pilot.id()).channel());
        assertTrue(pilot.campaign().fromBrief());
        assertNull(campaign.repository("gamma").workItem());

        merge(pilot);
        assertEquals(1, advance());
        merge(workItem(campaign, "gamma"));
        advance();

        assertEquals(CampaignStatus.DONE, campaign.status());
        var details = reader.details(campaign);
        assertEquals(2, details.summary().done());
    }

    @Test
    void aRepeatedStartOfWorkFindsItThere() {
        var campaign = started(Set.of("alpha"), Set.of("alpha"));
        advance();
        var id = campaign.repository("alpha").workItem();
        // As after a fault between the work item and the campaign.
        campaign.record(campaign.repository("alpha").started(null));

        advance();

        assertEquals(id, campaign.repository("alpha").workItem());
        assertEquals(1, workItems.size());
    }

    @Test
    void asksForASpecificationOfItsOwnWhereTheProjectDemandsOne() {
        riskClassOf.put("one", "regulated");
        workflowOf.put("default", new WorkflowRef("simple", "signed"));
        var campaign = started(Set.of("alpha", "gamma"), Set.of("alpha", "gamma"));

        var marked = reader.details(campaign).repositories().stream()
                .filter(CampaignDetails.Repository::ownSpecification)
                .map(CampaignDetails.Repository::name)
                .toList();
        assertEquals(List.of("alpha", "gamma"), marked);
        advance();

        assertTrue(!workItem(campaign, "alpha").campaign().fromBrief());
        assertTrue(!workItem(campaign, "gamma").campaign().fromBrief());
    }

    @Test
    void startsFromTheBriefInAWorkflowWithoutASpecificationStage() {
        workflowOf.put("one", new WorkflowRef("simple", "1.2.0"));
        riskClassOf.put("one", "regulated");
        var campaign = started(Set.of("alpha"), Set.of("alpha"));

        advance();

        assertTrue(workItem(campaign, "alpha").campaign().fromBrief());
    }

    @Test
    void needsAReasonForAProjectThatRequiresIterationsAndNamesIt() {
        iterating.add("one");
        var campaign = create();
        choose(campaign, Set.of("alpha"), Set.of("alpha"));

        var refused = start(campaign);
        refused(refused, CampaignRefusal.Reason.INVALID, "iteration of: one");
        assertTrue(workItems.isEmpty());

        change(campaign, "It is exploited now");
        assertTrue(start(campaign).isSuccess());
        advance();
        assertEquals("It is exploited now", workItem(campaign, "alpha").urgentReason());
    }

    @Test
    void aRepositoryThatIsGoneKeepsWaitingAndHoldsUpNoOtherOfItsGroup() {
        var campaign = started(Set.of("alpha", "gamma"), Set.of("alpha", "gamma"));
        configured.remove("alpha");
        delivering.remove("alpha");

        advance();

        assertEquals("It is no longer configured", campaign.repository("alpha").waitingReason());
        assertNull(campaign.repository("alpha").workItem());
        assertTrue(campaign.repository("gamma").workItem() != null);

        configured.add("alpha");
        advance();
        assertEquals("It no longer delivers pull requests", campaign.repository("alpha").waitingReason());
    }

    @Test
    void limitsAProjectOverTwoCampaigns() {
        var first = started(Set.of("alpha"), Set.of("alpha"));
        advance();
        var second = started(Set.of("beta", "gamma"), Set.of("beta", "gamma"));

        advance();

        // alpha and beta are of one project, whose limit is 1.
        assertNull(second.repository("beta").workItem());
        assertTrue(second.repository("gamma").workItem() != null);
        assertTrue(first.repository("alpha").workItem() != null);
    }

    @Test
    void stopsAfterABlockedPilotAndTouchesNothingMoreUntilAPersonResumes() {
        var campaign = started(Set.of("alpha", "gamma"), Set.of("alpha"));
        advance();
        var pilot = workItem(campaign, "alpha");
        pilot.block(pilot.runId(), "no luck");

        advance();

        assertEquals(CampaignStatus.STOPPED, campaign.status());
        assertEquals(StopCause.FAILURES, campaign.stopCause());
        assertNull(campaign.repository("gamma").workItem());

        var resume = new ResumeCampaignCommandHandler(campaigns, states)
                .handle(new ResumeCampaignCommand(campaign.id(), campaign.revision(), "ops", "Try the rest"));
        assertTrue(resume.isSuccess(), String.valueOf(resume.getResponse()));
        advance();
        assertEquals(CampaignStatus.RUNNING, campaign.status());
        assertTrue(campaign.repository("gamma").workItem() != null);
    }

    @Test
    void waitsForThePilotAlsoAfterAResume() {
        var campaign = started(Set.of("alpha", "gamma"), Set.of("alpha"));
        advance();
        var stop = new StopCampaignCommandHandler(campaigns, states)
                .handle(new StopCampaignCommand(campaign.id(), campaign.revision(), "ops", "wait"));
        assertTrue(stop.isSuccess());
        new ResumeCampaignCommandHandler(campaigns, states)
                .handle(new ResumeCampaignCommand(campaign.id(), campaign.revision(), "ops", "go"));

        advance();

        assertNull(campaign.repository("gamma").workItem());
    }

    @Test
    void stopsWhenTheBudgetIsReachedAndRefusesAResumeUnderIt() {
        var campaign = started(Set.of("alpha", "gamma"), Set.of("alpha"));
        advance();
        cost = BigDecimal.valueOf(50);

        advance();

        assertEquals(StopCause.BUDGET, campaign.stopCause());
        refused(
                new ResumeCampaignCommandHandler(campaigns, states)
                        .handle(new ResumeCampaignCommand(campaign.id(), campaign.revision(), "ops", "go")),
                CampaignRefusal.Reason.CONFLICT,
                "used up");
    }

    @Test
    void endsWithOrWithoutCancellingItsOpenWork() {
        var keeping = started(Set.of("alpha"), Set.of("alpha"));
        var cancelling = started(Set.of("gamma"), Set.of("gamma"));
        advance();
        var end = new EndCampaignCommandHandler(campaigns, workItemRepository);

        end.handle(new EndCampaignCommand(keeping.id(), keeping.revision(), "ops", false));
        end.handle(new EndCampaignCommand(cancelling.id(), cancelling.revision(), "ops", true));

        assertEquals(WorkItemStatus.RECEIVED, workItem(keeping, "alpha").status());
        assertEquals(WorkItemStatus.CANCELLED, workItem(cancelling, "gamma").status());
        assertEquals(0, advance());
    }

    @Test
    void leavesOutAWaitingRepository() {
        var campaign = started(Set.of("alpha", "gamma"), Set.of("alpha"));

        var response = new LeaveOutRepositoryCommandHandler(campaigns)
                .handle(new LeaveOutRepositoryCommand(campaign.id(), campaign.revision(), "gamma", "ops"));
        assertTrue(response.isSuccess());
        advance();
        merge(workItem(campaign, "alpha"));
        advance();

        assertEquals(CampaignStatus.DONE, campaign.status());
        assertNull(campaign.repository("gamma").workItem());
    }

    @Test
    void refusesAChangeThatWasMadeForAnOlderRevision() {
        var campaign = create();
        choose(campaign, Set.of("alpha"), Set.of("alpha"));

        refused(
                new StartCampaignCommandHandler(campaigns, repositories, projects, clock)
                        .handle(new StartCampaignCommand(campaign.id(), 1, "ops")),
                CampaignRefusal.Reason.CONFLICT,
                "meanwhile");
    }

    @Test
    void searchesRepositoriesOneByOneAndStoresWhatTheyAnswer() {
        var campaign = create();

        var first = claim().orElseThrow();
        var second = claim().orElseThrow();
        assertEquals("alpha", first.repository());
        assertEquals("beta", second.repository());
        store(first, answer(SearchState.UNKNOWN, false));
        store(second, answer(SearchState.FOUND, false));

        assertEquals(SearchState.UNKNOWN, campaign.repository("alpha").search().state());
        assertEquals(1, campaign.repository("beta").search().matches().size());
        assertEquals("gamma", claim().orElseThrow().repository());
    }

    @Test
    void claimsALostSearchAgainAndGivesUpAfterTheLastAttempt() {
        var campaign = create();
        configureOnly(campaign, "alpha");

        for (int attempt = 1; attempt <= 3; attempt++) {
            assertEquals(attempt, claim().orElseThrow().attempt());
            assertTrue(claim().isEmpty());
            now = now.plus(Duration.ofMinutes(16));
        }

        assertTrue(claim().isEmpty());
        assertEquals(SearchState.UNKNOWN, campaign.repository("alpha").search().state());
        assertTrue(campaign.repository("alpha").search().reason().contains("3 attempts"));
    }

    @Test
    void triesARetryableFailureLaterAndKeepsTheLastReason() {
        var campaign = create();
        configureOnly(campaign, "alpha");

        for (int attempt = 1; attempt <= 3; attempt++) {
            store(claim().orElseThrow(), answer(SearchState.UNKNOWN, true));
            assertTrue(claim().isEmpty(), "it waits before the next attempt");
            now = now.plus(Duration.ofMinutes(2));
        }

        assertEquals(SearchState.UNKNOWN, campaign.repository("alpha").search().state());
        assertEquals("because", campaign.repository("alpha").search().reason());
    }

    @Test
    void ignoresAnAnswerForAnEarlierCriterionOrALostClaim() {
        var campaign = create();
        var old = claim().orElseThrow();
        change(campaign, null, new SearchCriterion.Text("other", List.of()));

        store(old, answer(SearchState.FOUND, false));
        assertEquals(SearchState.WAITING, campaign.repository("alpha").search().state());

        var lost = claim().orElseThrow();
        now = now.plus(Duration.ofMinutes(16));
        claim();
        store(lost, answer(SearchState.FOUND, false));
        assertEquals(SearchState.WAITING, campaign.repository("alpha").search().state());
    }

    private void configureOnly(Campaign campaign, String repository) {
        for (var member : campaign.repositories()) {
            if (!member.name().equals(repository)) {
                campaign.record(member.searched(
                        dev.asf.workmanagement.core.domain.model.RepositorySearchState.unknown("x")));
            }
        }
    }

    private static SearchAnswer answer(SearchState state, boolean retryable) {
        return new SearchAnswer(
                state,
                state == SearchState.UNKNOWN ? "because" : null,
                state == SearchState.FOUND ? List.of(new SearchMatch("pom.xml", "a:b", "1.0")) : List.of(),
                false,
                null,
                retryable);
    }

    private Optional<SearchTask> claim() {
        var response = new ClaimCampaignSearchCommandHandler(campaigns, Duration.ofMinutes(15), clock)
                .handle(new ClaimCampaignSearchCommand());
        return ((List<?>) response.getResponse()).stream().map(SearchTask.class::cast).findFirst();
    }

    private void store(SearchTask task, SearchAnswer answer) {
        new StoreCampaignSearchCommandHandler(campaigns, Duration.ofMinutes(1), 3, clock)
                .handle(new StoreCampaignSearchCommand(
                        task.campaign(), task.repository(), task.criterionRevision(), task.attempt(), answer));
    }

    private static Campaign.Description description(String urgentReason, SearchCriterion criterion) {
        return new Campaign.Description(
                "Update b", "Do ```it```", List.of("It is updated"), criterion, Campaign.RequestedLimits.NONE, BigDecimal.valueOf(40),
                urgentReason);
    }

    private Campaign create() {
        var response = new CreateCampaignCommandHandler(campaigns, repositories, clock, LIMITS)
                .handle(new CreateCampaignCommand(
                        description(null, new SearchCriterion.Dependency("Maven", "a:b", "2.0")), "ops"));
        assertTrue(response.isSuccess(), String.valueOf(response.getResponse()));
        return stored.get((UUID) response.getResponse());
    }

    private void change(Campaign campaign, String urgentReason) {
        change(campaign, urgentReason, campaign.criterion());
    }

    private void change(Campaign campaign, String urgentReason, SearchCriterion criterion) {
        var response = new ChangeCampaignCommandHandler(campaigns)
                .handle(new ChangeCampaignCommand(
                        campaign.id(), campaign.revision(), description(urgentReason, criterion)));
        assertTrue(response.isSuccess(), String.valueOf(response.getResponse()));
    }

    private void choose(Campaign campaign, Set<String> targets, Set<String> pilot) {
        var response = new ChooseCampaignTargetsCommandHandler(campaigns)
                .handle(new ChooseCampaignTargetsCommand(campaign.id(), campaign.revision(), targets, pilot));
        assertTrue(response.isSuccess(), String.valueOf(response.getResponse()));
    }

    private DomainCommandResponse start(Campaign campaign) {
        return new StartCampaignCommandHandler(campaigns, repositories, projects, clock)
                .handle(new StartCampaignCommand(campaign.id(), campaign.revision(), "ops"));
    }

    private Campaign started(Set<String> targets, Set<String> pilot) {
        var campaign = create();
        now = now.plusSeconds(1);
        choose(campaign, targets, pilot);
        var response = start(campaign);
        assertTrue(response.isSuccess(), String.valueOf(response.getResponse()));
        return campaign;
    }

    private int advance() {
        return (int) new AdvanceCampaignsCommandHandler(
                        campaigns, states, workItemRepository, projects, repositories, briefRule, clock)
                .handle(new AdvanceCampaignsCommand())
                .getResponse();
    }

    private WorkItem workItem(Campaign campaign, String repository) {
        return workItems.get(campaign.repository(repository).workItem());
    }

    private void merge(WorkItem workItem) {
        workItem.merged();
        pullRequests.put(
                workItem.id(),
                new PullRequestView(workItem.id(), DeliveryStatus.MERGED, 1, "https://x/1", "b", "c", null));
    }

    private static List<String> names(Campaign campaign) {
        return campaign.repositories().stream().map(member -> member.name()).toList();
    }

    private static void refused(DomainCommandResponse response, CampaignRefusal.Reason reason, String part) {
        assertTrue(!response.isSuccess(), "not refused");
        var refusal = (CampaignRefusal) response.getResponse();
        assertEquals(reason, refusal.reason(), refusal.message());
        assertTrue(refusal.message().contains(part), refusal.message());
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.util.function.BiFunction<String, Object[], Object> answer) {
        return (T) Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type},
                (_, method, arguments) -> answer.apply(method.getName(), arguments));
    }
}
