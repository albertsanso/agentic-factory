package dev.asf.controlplane;

import dev.asf.agentexecution.adapter.api.AgentReleasesAdapter;
import dev.asf.agentexecution.adapter.api.RunApiAdapter;
import dev.asf.agentexecution.adapter.api.RunCostsAdapter;
import dev.asf.agentexecution.adapter.api.RunModelsAdapter;
import dev.asf.agentexecution.adapter.api.RunHistoryAdapter;
import dev.asf.agentexecution.adapter.api.StageResultsAdapter;
import dev.asf.agentexecution.api.AgentReleases;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.api.RunModels;
import dev.asf.agentexecution.api.RunHistory;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.platform.observability.FinishedSpans;
import dev.asf.platform.observability.Spans;
import io.micrometer.observation.ObservationRegistry;
import dev.asf.changedelivery.adapter.api.ChangeDeliveryApiAdapter;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.client.HttpSandboxClient;
import dev.asf.governance.adapter.api.GateApiAdapter;
import dev.asf.governance.adapter.api.GateRecordsAdapter;
import dev.asf.governance.adapter.api.RiskTiersAdapter;
import dev.asf.governance.api.GateApi;
import dev.asf.governance.api.GateRecords;
import dev.asf.governance.api.RiskTiers;
import dev.asf.knowledge.adapter.api.ArtifactStoreAdapter;
import dev.asf.knowledge.adapter.api.ArtifactTypesAdapter;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.ArtifactTypes;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import dev.asf.projectworkflow.adapter.api.WorkflowsAdapter;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.adapter.api.WorkItemApiAdapter;
import dev.asf.workmanagement.api.WorkItemApi;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** What the contexts in this process offer each other, and what they use of other processes. */
@Configuration
class ContextConfiguration {

    @Bean
    WorkItemApi workItemApi(CommandBus commands, QueryBus queries) {
        return new WorkItemApiAdapter(commands, queries);
    }

    @Bean
    Workflows workflows(QueryBus queries) {
        return new WorkflowsAdapter(queries);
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
    GateApi gateApi(CommandBus commands) {
        return new GateApiAdapter(commands);
    }

    @Bean
    ChangeDeliveryApi changeDeliveryApi(CommandBus commands, QueryBus queries) {
        return new ChangeDeliveryApiAdapter(commands, queries);
    }

    @Bean
    GateRecords gateRecords(QueryBus queries) {
        return new GateRecordsAdapter(queries);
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
        factory.setReadTimeout(Duration.ofMinutes(5));
        return new HttpSandboxClient(
                RestClient.builder()
                .baseUrl(url)
                .requestFactory(factory)
                // Also sends the trace context.
                .observationRegistry(observations)
                .requestInterceptor(new BearerTokenInterceptor(identity, ServiceName.EXECUTION, clock))
                .build());
    }
}
