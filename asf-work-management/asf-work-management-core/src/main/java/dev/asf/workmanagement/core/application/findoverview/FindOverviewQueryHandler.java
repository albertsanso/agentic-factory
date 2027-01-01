package dev.asf.workmanagement.core.application.findoverview;

import dev.asf.governance.api.AutomaticMerges;
import dev.asf.governance.api.MergeSamples;
import dev.asf.workmanagement.core.ChangeWork;
import java.util.function.Function;
import java.util.stream.Collectors;
import dev.asf.governance.api.WorkHistory;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.CampaignReader;
import dev.asf.workmanagement.core.CampaignSummary;
import dev.asf.workmanagement.core.domain.model.CampaignStatus;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import dev.asf.workmanagement.core.ActiveIterations;
import dev.asf.workmanagement.core.BlockedWork;
import dev.asf.workmanagement.core.Overview;
import dev.asf.workmanagement.core.Overview.Waiting;
import dev.asf.workmanagement.core.StageCounts;
import dev.asf.workmanagement.core.VisibleProjects;
import dev.asf.workmanagement.core.domain.model.WorkItemAction;
import dev.asf.workmanagement.core.domain.port.WorkFigures;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindOverviewQueryHandler extends DomainQueryHandler<FindOverviewQuery, Overview> {

    /** How many blocked work items are named; the others are only counted. */
    static final int LONGEST = 20;

    private final WorkFigures workItems;
    private final Workflows workflows;
    private final Projects projects;
    private final WorkHistory history;
    private final ActiveIterations iterations;
    private final CampaignRepository campaigns;
    private final CampaignReader campaignReader;
    private final MergeSamples samples;
    private final AutomaticMerges merges;

    public FindOverviewQueryHandler(
            WorkFigures workItems,
            Workflows workflows,
            Projects projects,
            WorkHistory history,
            ActiveIterations iterations,
            CampaignRepository campaigns,
            CampaignReader campaignReader,
            MergeSamples samples,
            AutomaticMerges merges) {
        this.workItems = workItems;
        this.workflows = workflows;
        this.projects = projects;
        this.history = history;
        this.iterations = iterations;
        this.campaigns = campaigns;
        this.campaignReader = campaignReader;
        this.samples = samples;
        this.merges = merges;
    }

    @Override
    public DomainQueryResponse<Overview> handle(FindOverviewQuery query) {
        var visible = VisibleProjects.of(projects.accessOf(query.user()), query.projects());
        return DomainQueryResponse.sucessResponse(new Overview(
                StageCounts.of(workItems.open(visible), this::stages),
                blocked(query.user(), visible),
                iterations.of(visible),
                campaigns(query.user()),
                reviews(query.user(), visible),
                stop(query.user())));
    }

    /** Those that have started and not ended, for who sees every project: campaigns reach across them. */
    private List<CampaignSummary> campaigns(String user) {
        if (!projects.accessOf(user).every()) {
            return List.of();
        }
        return campaigns.findAll().stream()
                .filter(campaign -> campaign.status() == CampaignStatus.RUNNING
                        || campaign.status() == CampaignStatus.STOPPED)
                .map(campaignReader::summary)
                .toList();
    }

    /** Governance says which the user can review; of those, the ones in the projects that are asked for. */
    private List<Overview.WaitingReview> reviews(String user, Optional<Set<String>> visible) {
        var waiting = samples.waitingFor(user);
        if (waiting.isEmpty()) {
            return List.of();
        }
        var works = workItems.changes(waiting.stream().map(MergeSamples.Pending::workItemId).toList(), visible)
                .stream()
                .collect(Collectors.toMap(ChangeWork::id, Function.identity()));
        return waiting.stream()
                .filter(pending -> works.containsKey(pending.workItemId()))
                .map(pending -> new Overview.WaitingReview(works.get(pending.workItemId()), pending.since()))
                .toList();
    }

    /** Operators and auditors, who see every project, see a stop with who made it. */
    private Overview.AutomaticStop stop(String user) {
        return projects.accessOf(user).every()
                ? merges.stop()
                        .map(stop -> new Overview.AutomaticStop(stop.actor(), stop.at()))
                        .orElse(null)
                : null;
    }

    private List<String> stages(WorkflowRef workflow) {
        return workflows.find(workflow).stream()
                .flatMap(definition -> definition.stages().stream())
                .map(CompiledWorkflow.Stage::id)
                .toList();
    }

    /** Whoever may submit work to a project may answer and retry it, so nothing waits for somebody who only reads. */
    private Overview.Blocked blocked(String user, Optional<Set<String>> visible) {
        var maySubmit = new HashMap<String, Boolean>();
        var actionable = workItems.blocked(visible).stream()
                .filter(work -> work.actions().contains(WorkItemAction.ANSWER)
                        || work.actions().contains(WorkItemAction.RETRY))
                .filter(work -> maySubmit.computeIfAbsent(work.project(), key -> projects.maySubmit(user, key)))
                .toList();
        var since = history.lastBlocked(actionable.stream().map(BlockedWork::id).toList());
        var longest = actionable.stream()
                .map(work -> since.containsKey(work.id())
                        ? new Waiting(work, since.get(work.id()), true)
                        // It was blocked before the journal existed.
                        : new Waiting(work, work.receivedAt(), false))
                .sorted(Comparator.comparing(Waiting::since)
                        .thenComparing(waiting -> waiting.work().id().value()))
                .limit(LONGEST)
                .toList();
        return new Overview.Blocked(actionable.size(), longest);
    }
}
