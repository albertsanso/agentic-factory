package dev.asf.controlplane;

import dev.asf.workmanagement.adapter.api.IncidentWorkAdapter;
import dev.asf.workmanagement.api.IncidentWork;
import dev.asf.governance.api.MergeReviewed;
import dev.asf.agentexecution.core.application.recordreviewedchange.RecordReviewedChangeCommand;
import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.governance.core.application.drawmergesample.DrawMergeSampleCommand;
import dev.asf.platform.messaging.Subscription;
import java.util.Objects;
import dev.asf.governance.adapter.api.AutomaticMergesAdapter;
import dev.asf.governance.adapter.api.MergeSamplesAdapter;
import dev.asf.governance.api.AutomaticMerges;
import dev.asf.governance.api.MergeSamples;
import dev.asf.agentexecution.adapter.api.AgentReleasesAdapter;
import dev.asf.agentexecution.adapter.api.RunApiAdapter;
import dev.asf.agentexecution.adapter.api.RunCostsAdapter;
import dev.asf.agentexecution.adapter.api.RunHistoryAdapter;
import dev.asf.agentexecution.adapter.api.RunModelsAdapter;
import dev.asf.agentexecution.adapter.api.StageResultsAdapter;
import dev.asf.agentexecution.api.AgentReleases;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.api.RunHistory;
import dev.asf.agentexecution.api.RunModels;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.changedelivery.adapter.api.ChangeDeliveryApiAdapter;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.client.HttpSandboxClient;
import dev.asf.governance.adapter.api.ActivePolicyAdapter;
import dev.asf.governance.api.ActivePolicy;
import dev.asf.governance.adapter.api.GateApiAdapter;
import dev.asf.governance.adapter.api.GateDecisionsAdapter;
import dev.asf.governance.adapter.api.GateRecordsAdapter;
import dev.asf.governance.adapter.api.RiskTiersAdapter;
import dev.asf.governance.adapter.api.WorkHistoryAdapter;
import dev.asf.governance.api.GateApi;
import dev.asf.governance.api.GateDecisions;
import dev.asf.governance.api.GateRecords;
import dev.asf.governance.api.RiskTiers;
import dev.asf.governance.api.WorkHistory;
import dev.asf.knowledge.adapter.api.ArtifactStoreAdapter;
import dev.asf.knowledge.adapter.api.ArtifactTypesAdapter;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.ArtifactTypes;
import dev.asf.platform.observability.FinishedSpans;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import dev.asf.projectworkflow.adapter.api.ProjectsAdapter;
import dev.asf.governance.adapter.api.RecordedRisksAdapter;
import dev.asf.governance.api.RecordedRisks;
import dev.asf.workmanagement.adapter.api.RecentWorkAdapter;
import dev.asf.workmanagement.api.RecentWork;
import dev.asf.projectworkflow.adapter.api.WorkflowsAdapter;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.adapter.api.TaskApiAdapter;
import dev.asf.workmanagement.adapter.api.WorkItemApiAdapter;
import dev.asf.workmanagement.api.IterationApi;
import dev.asf.workmanagement.adapter.api.IterationApiAdapter;
import dev.asf.workmanagement.adapter.api.ReleaseTracesAdapter;
import dev.asf.workmanagement.adapter.api.WorkOutcomesAdapter;
import dev.asf.workmanagement.api.TaskApi;
import dev.asf.workmanagement.api.ReleaseTraces;
import dev.asf.changedelivery.adapter.api.ReleaseSignOffsAdapter;
import dev.asf.changedelivery.api.ReleaseSignOffs;
import dev.asf.changedelivery.adapter.api.ReleaseRecordsAdapter;
import dev.asf.changedelivery.api.ReleaseRecords;
import dev.asf.governance.adapter.api.ProvenanceRecordsAdapter;
import dev.asf.governance.api.ProvenanceRecords;
import dev.asf.workmanagement.api.WorkOutcomes;
import dev.asf.workmanagement.api.WorkItemApi;
import io.micrometer.observation.ObservationRegistry;
import java.util.Optional;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Path;
import dev.asf.workmanagement.adapter.api.IntentIntakeAdapter;
import dev.asf.workmanagement.api.IntentIntake;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** What the contexts in this process offer each other, and what they use of other processes. */
@Configuration
class ContextConfiguration {

    @Bean
    IncidentWork incidentWork(CommandBus commands) {
        return new IncidentWorkAdapter(commands);
    }

    @Bean
    WorkItemApi workItemApi(CommandBus commands, QueryBus queries) {
        return new WorkItemApiAdapter(commands, queries);
    }

    @Bean
    IntentIntake intentIntake(CommandBus commands, QueryBus queries) {
        return new IntentIntakeAdapter(commands, queries);
    }

    @Bean
    IterationApi iterationApi(QueryBus queries) {
        return new IterationApiAdapter(queries);
    }

    @Bean
    TaskApi tasks(CommandBus commands, QueryBus queries) {
        return new TaskApiAdapter(commands, queries);
    }

    @Bean
    Workflows workflows(QueryBus queries) {
        return new WorkflowsAdapter(queries);
    }

    @Bean
    Projects projects(QueryBus queries, @Lazy CommandBus commands) {
        return new ProjectsAdapter(queries, commands);
    }

    @Bean
    ActivePolicy activePolicy(QueryBus queries) {
        return new ActivePolicyAdapter(queries);
    }

    /** Governance and quality ask it who may decide. */
    @Bean
    ProjectApprovers projectApprovers(ApiUsers users, @Lazy Projects projects, @Lazy WorkItemApi workItems) {
        return new ProjectApprovers(users, projects, workItems);
    }

    @Bean
    ProjectSeparation projectSeparation(Projects projects, WorkItemApi workItems, QueryBus queries) {
        return new ProjectSeparation(projects, workItems, queries);
    }

    @Bean
    RunApi runApi(CommandBus commands, QueryBus queries) {
        return new RunApiAdapter(commands, queries);
    }

    @Bean
    AgentReleases agentReleases(QueryBus queries) {
        return new AgentReleasesAdapter(queries);
    }

    @Bean
    RunCosts runCosts(QueryBus queries) {
        return new RunCostsAdapter(queries);
    }

    @Bean
    RunModels runModels(QueryBus queries) {
        return new RunModelsAdapter(queries);
    }

    @Bean
    StageResults stageResults(QueryBus queries) {
        return new StageResultsAdapter(queries);
    }

    @Bean
    RunHistory runHistory(QueryBus queries) {
        return new RunHistoryAdapter(queries);
    }

    @Bean
    ArtifactStore artifactStore(CommandBus commands, QueryBus queries) {
        return new ArtifactStoreAdapter(commands, queries);
    }

    @Bean
    ArtifactTypes artifactTypes(QueryBus queries) {
        return new ArtifactTypesAdapter(queries);
    }

    @Bean
    GateApi gateApi(CommandBus commands, QueryBus queries) {
        return new GateApiAdapter(commands, queries);
    }

    @Bean
    ChangeDeliveryApi changeDeliveryApi(CommandBus commands, QueryBus queries) {
        return new ChangeDeliveryApiAdapter(commands, queries);
    }

    @Bean
    AutomaticMerges automaticMerges(QueryBus queries) {
        return new AutomaticMergesAdapter(queries);
    }

    @Bean
    MergeSamples mergeSamples(QueryBus queries) {
        return new MergeSamplesAdapter(queries);
    }

    /** A defect counts against the version that wrote the change. */
    @Bean
    Subscription<MergeReviewed> countReviewOfAMergedChange(CommandBus commands) {
        return new Subscription<>(MergeReviewed.class, (_, event) -> {
            var response = commands.push(new RecordReviewedChangeCommand(event.workItemId(), event.defect()));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    /** A merge by a person is passed on too: the use case says that it is never drawn. */
    @Bean
    Subscription<PullRequestMerged> drawSampleOfAnAutomaticMerge(CommandBus commands) {
        return new Subscription<>(PullRequestMerged.class, (_, event) -> {
            var response = commands.push(new DrawMergeSampleCommand(
                    event.workItemId(), Objects.toString(event.mergeCommit(), ""), event.byTheFactory()));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    @Bean
    GateDecisions gateDecisions(CommandBus commands, QueryBus queries) {
        return new GateDecisionsAdapter(commands, queries);
    }

    @Bean
    GateRecords gateRecords(QueryBus queries) {
        return new GateRecordsAdapter(queries);
    }

    @Bean
    WorkHistory workHistory(QueryBus queries) {
        return new WorkHistoryAdapter(queries);
    }

    @Bean
    ProvenanceRecords provenanceRecords(QueryBus queries) {
        return new ProvenanceRecordsAdapter(queries);
    }

    @Bean
    ReleaseRecords releaseRecords(QueryBus queries) {
        return new ReleaseRecordsAdapter(queries);
    }

    @Bean
    ReleaseSignOffs releaseSignOffs(QueryBus queries) {
        return new ReleaseSignOffsAdapter(queries);
    }

    @Bean
    ReleaseTraces releaseTraces(QueryBus queries) {
        return new ReleaseTracesAdapter(queries);
    }

    @Bean
    WorkOutcomes workOutcomes(QueryBus queries) {
        return new WorkOutcomesAdapter(queries);
    }

    @Bean
    RiskTiers riskTiers(QueryBus queries) {
        return new RiskTiersAdapter(queries);
    }

    @Bean
    TokenIssuer tokenIssuer(@Value("${asf.service-key-file}") String keyFile, Clock clock) {
        // Not injected as a Path: Spring would read a relative one as a resource of the web application.
        return TokenIssuer.read(ServiceName.CONTROL_PLANE, Path.of(keyFile), clock);
    }

    @Bean
    RunTimeline runTimeline(Spans spans, FinishedSpans finished) {
        return new RunSpans(spans, finished);
    }

    @Bean
    SandboxApi sandboxApi(
            @Value("${asf.execution-url}") URI url,
            TokenIssuer identity,
            Clock clock,
            ObservationRegistry observations) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        // A command in a sandbox may take 10 minutes.
        factory.setReadTimeout(Duration.ofMinutes(11));
        return new HttpSandboxClient(
                RestClient.builder()
                .baseUrl(url)
                .requestFactory(factory)
                // Also sends the trace context.
                .observationRegistry(observations)
                .requestInterceptor(new BearerTokenInterceptor(identity, ServiceName.EXECUTION, clock))
                .build());
    }

    @Bean
    RecordedRisks recordedRisks(QueryBus queries) {
        return new RecordedRisksAdapter(queries);
    }

    @Bean
    RecentWork recentWork(QueryBus queries) {
        return new RecentWorkAdapter(queries);
    }
}
