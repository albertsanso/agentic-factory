package dev.asf.controlplane;

import dev.asf.operations.api.IncidentAnalyses;
import dev.asf.operations.api.IncidentPrepared;
import dev.asf.operations.api.IncidentReported;
import dev.asf.operations.core.application.publishincidentreport.PublishIncidentReportCommand;
import dev.asf.changedelivery.api.BaseBranchBroken;
import dev.asf.workmanagement.core.application.requestdiagnosis.RequestDiagnosisCommand;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.agentexecution.api.TaskMergeConflict;
import dev.asf.agentexecution.api.TaskMergeFailed;
import dev.asf.agentexecution.api.TaskMerged;
import dev.asf.workmanagement.api.TaskApi;
import dev.asf.workmanagement.api.TasksBlocked;
import dev.asf.workmanagement.api.TasksFinished;
import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.DeliveryFailed;
import dev.asf.changedelivery.api.PullRequestClosed;
import dev.asf.changedelivery.api.PullRequestFeedback;
import dev.asf.changedelivery.api.DiagnosisPosted;
import dev.asf.changedelivery.api.DiagnosisPrepared;
import dev.asf.changedelivery.core.application.preparediagnosis.PrepareDiagnosisCommand;
import dev.asf.workmanagement.api.DiagnosisRequested;
import dev.asf.changedelivery.api.PullRequestImported;
import dev.asf.agentexecution.api.ProposalEnded;
import dev.asf.changedelivery.api.ReleaseRequested;
import dev.asf.changedelivery.api.ReleaseSigned;
import dev.asf.changedelivery.core.application.tagrelease.TagReleaseCommand;
import dev.asf.changedelivery.core.application.finishreleasedraft.FinishReleaseDraftCommand;
import dev.asf.changedelivery.core.application.readrelease.ReadReleaseCommand;
import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.changedelivery.api.PullRequestOpened;
import dev.asf.changedelivery.api.ReviewPosted;
import dev.asf.changedelivery.core.application.importpullrequest.ImportPullRequestCommand;
import dev.asf.changedelivery.core.application.deliverchange.DeliverChangeCommand;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.governance.api.GateApi;
import dev.asf.governance.api.GateDecided;
import dev.asf.orchestrator.dbos.AbandonedTransitions;
import dev.asf.orchestrator.dbos.DeliveryWorkflow;
import dev.asf.orchestrator.dbos.WorkflowStarter;
import dev.asf.orchestrator.dbos.FailedTransitions;
import dev.asf.orchestrator.rest.FailedTransitionController;
import dev.asf.platform.messaging.Subscription;
import dev.asf.quality.api.StageVerified;
import dev.asf.quality.api.VerificationApi;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.DeliveryRequested;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.api.ReviewRequested;
import dev.asf.workmanagement.api.StageRequested;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.dbos.transact.DBOS;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.QueryBus;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class OrchestratorConfiguration {

    @Bean
    DeliveryWorkflow deliveryWorkflow(
            DBOS dbos,
            QueryBus queries,
            WorkItemApi workItems,
            RunApi runs,
            Workflows workflows,
            GateApi gates,
            ChangeDeliveryApi changeDelivery,
            VerificationApi verifications,
            StageResults stageResults,
            TaskApi tasks,
            Spans spans,
            IncidentAnalyses incidents) {
        return new DeliveryWorkflow(
                dbos, queries, workItems, runs, workflows, gates, changeDelivery, verifications, stageResults,
                tasks, spans, incidents);
    }

    @Bean
    WorkflowStarter workflowStarter(DBOS dbos, DeliveryWorkflow delivery) {
        return new WorkflowStarter(dbos, delivery);
    }

    @Bean
    FailedTransitions failedTransitions(DBOS dbos, @Value("${dbos.application.version}") String version) {
        return new FailedTransitions(dbos, version);
    }

    @Bean
    AbandonedTransitions abandonedTransitions(
            DBOS dbos,
            @Value("${dbos.application.version}") String version,
            @Value("${asf.transitions.abandoned-after}") Duration abandonedAfter,
            @Value("${asf.transitions.max-takeovers}") int maxTakeovers,
            Clock clock) {
        return new AbandonedTransitions(dbos, version, abandonedAfter, maxTakeovers, clock);
    }

    @Bean
    FailedTransitionController failedTransitionController(FailedTransitions transitions) {
        return new FailedTransitionController(transitions);
    }

    @Bean
    Subscription<IntentReceived> onIntentReceived(WorkflowStarter starter) {
        return new Subscription<>(IntentReceived.class, starter::on);
    }

    /**
     * The pull request of a review is imported outside any workflow, as cloning is slow: a handler that throws is
     * retried by the outbox with growing delays.
     */
    @Bean
    Subscription<ReviewRequested> onReviewRequested(CommandBus commands, Spans spans) {
        return new Subscription<>(ReviewRequested.class, (_, event) -> {
            try (var span = spans.open(Telemetry.DELIVERY_SPAN)) {
                span.set(Telemetry.WORK_ITEM_ID, event.workItemId().value().toString());
                var response = commands.push(new ImportPullRequestCommand(event.workItemId()));
                if (!response.isSuccess()) {
                    span.fail();
                    throw new IllegalStateException(String.valueOf(response.getResponse()));
                }
            }
        });
    }

    /** The commits of a release are read outside any workflow, as it takes many calls. */
    @Bean
    Subscription<ProposalEnded> onReleaseDraftEnded(CommandBus commands) {
        // Proposals of iterations end here too; the release knows its own drafts and leaves those alone.
        return new Subscription<>(ProposalEnded.class, (_, event) -> {
            var failure = event.outcome().equals("SUCCEEDED")
                    ? null
                    : event.reason() == null ? "The agent wrote nothing" : event.reason();
            var response = commands.push(new FinishReleaseDraftCommand(event.proposalId().value(), failure));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    @Bean
    Subscription<ReleaseRequested> onReleaseRequested(CommandBus commands) {
        return new Subscription<>(ReleaseRequested.class, (_, event) -> {
            var response = commands.push(new ReadReleaseCommand(event.project(), event.number()));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    /** The last signature tags the signed commits, outside any workflow as it calls the platform. */
    @Bean
    Subscription<ReleaseSigned> onReleaseSigned(CommandBus commands) {
        return new Subscription<>(ReleaseSigned.class, (_, event) -> {
            var response = commands.push(new TagReleaseCommand(event.project(), event.number()));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    /** A broken base branch becomes a work item, one for each event. */
    @Bean
    Subscription<BaseBranchBroken> onBaseBranchBroken(CommandBus commands) {
        return new Subscription<>(BaseBranchBroken.class, (eventId, event) -> {
            var id = new WorkItemId(java.util.UUID.nameUUIDFromBytes(
                    ("broken:" + eventId).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            var response = commands.push(RequestDiagnosisCommand.ofBranch(
                    id, event.repository(), event.branch(), event.commit(), event.lastPassed()));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    /** Reading a failed build and fetching its code is slow, so it runs outside any workflow, as an import does. */
    @Bean
    Subscription<DiagnosisRequested> onDiagnosisRequested(CommandBus commands, Spans spans) {
        return new Subscription<>(DiagnosisRequested.class, (_, event) -> {
            try (var span = spans.open(Telemetry.DELIVERY_SPAN)) {
                span.set(Telemetry.WORK_ITEM_ID, event.workItemId().value().toString());
                var response = commands.push(new PrepareDiagnosisCommand(event.workItemId()));
                if (!response.isSuccess()) {
                    span.fail();
                    throw new IllegalStateException(String.valueOf(response.getResponse()));
                }
            }
        });
    }

    @Bean
    Subscription<DiagnosisPrepared> onDiagnosisPrepared(WorkflowStarter starter) {
        return new Subscription<>(DiagnosisPrepared.class, starter::on);
    }

    @Bean
    Subscription<DiagnosisPosted> onDiagnosisPosted(WorkflowStarter starter) {
        return new Subscription<>(DiagnosisPosted.class, starter::on);
    }

    @Bean
    Subscription<IncidentPrepared> onIncidentPrepared(WorkflowStarter starter) {
        return new Subscription<>(IncidentPrepared.class, starter::on);
    }

    @Bean
    Subscription<IncidentReported> onIncidentReported(WorkflowStarter starter) {
        return new Subscription<>(IncidentReported.class, starter::on);
    }

    @Bean
    Subscription<PullRequestImported> onPullRequestImported(WorkflowStarter starter) {
        return new Subscription<>(PullRequestImported.class, starter::on);
    }

    @Bean
    Subscription<ReviewPosted> onReviewPosted(WorkflowStarter starter) {
        return new Subscription<>(ReviewPosted.class, starter::on);
    }

    @Bean
    Subscription<RunCompleted> onRunCompleted(WorkflowStarter starter) {
        return new Subscription<>(RunCompleted.class, starter::on);
    }

    @Bean
    Subscription<StageVerified> onStageVerified(WorkflowStarter starter) {
        return new Subscription<>(StageVerified.class, starter::on);
    }

    @Bean
    Subscription<RunFailed> onRunFailed(WorkflowStarter starter) {
        return new Subscription<>(RunFailed.class, starter::on);
    }

    @Bean
    Subscription<DefectsFound> onDefectsFound(WorkflowStarter starter) {
        return new Subscription<>(DefectsFound.class, starter::on);
    }

    @Bean
    Subscription<TaskMerged> onTaskMerged(WorkflowStarter starter) {
        return new Subscription<>(TaskMerged.class, starter::on);
    }

    @Bean
    Subscription<TaskMergeConflict> onTaskMergeConflict(WorkflowStarter starter) {
        return new Subscription<>(TaskMergeConflict.class, starter::on);
    }

    @Bean
    Subscription<TaskMergeFailed> onTaskMergeFailed(WorkflowStarter starter) {
        return new Subscription<>(TaskMergeFailed.class, starter::on);
    }

    @Bean
    Subscription<TasksFinished> onTasksFinished(WorkflowStarter starter) {
        return new Subscription<>(TasksFinished.class, starter::on);
    }

    @Bean
    Subscription<TasksBlocked> onTasksBlocked(WorkflowStarter starter) {
        return new Subscription<>(TasksBlocked.class, starter::on);
    }

    @Bean
    Subscription<StageRequested> onStageRequested(WorkflowStarter starter) {
        return new Subscription<>(StageRequested.class, starter::on);
    }

    @Bean
    Subscription<GateDecided> onGateDecided(WorkflowStarter starter) {
        return new Subscription<>(GateDecided.class, starter::on);
    }

    @Bean
    Subscription<WorkItemCancelled> onWorkItemCancelled(WorkflowStarter starter) {
        return new Subscription<>(WorkItemCancelled.class, starter::on);
    }

    @Bean
    Subscription<PullRequestOpened> onPullRequestOpened(WorkflowStarter starter) {
        return new Subscription<>(PullRequestOpened.class, starter::on);
    }

    @Bean
    Subscription<PullRequestFeedback> onPullRequestFeedback(WorkflowStarter starter) {
        return new Subscription<>(PullRequestFeedback.class, starter::on);
    }

    @Bean
    Subscription<PullRequestMerged> onPullRequestMerged(WorkflowStarter starter) {
        return new Subscription<>(PullRequestMerged.class, starter::on);
    }

    @Bean
    Subscription<PullRequestClosed> onPullRequestClosed(WorkflowStarter starter) {
        return new Subscription<>(PullRequestClosed.class, starter::on);
    }

    @Bean
    Subscription<DeliveryFailed> onDeliveryFailed(WorkflowStarter starter) {
        return new Subscription<>(DeliveryFailed.class, starter::on);
    }

    /**
     * Change delivery does the slow work of a delivery outside any workflow: a handler that throws is retried by
     * the outbox with growing delays, which is what an unavailable platform needs.
     */
    @Bean
    Subscription<DeliveryRequested> onDeliveryRequested(CommandBus commands, Spans spans) {
        return new Subscription<>(DeliveryRequested.class, (_, event) -> {
            try (var span = spans.open(Telemetry.DELIVERY_SPAN)) {
                span.set(Telemetry.WORK_ITEM_ID, event.workItemId().value().toString());
                // The analysis of an incident delivers a report, which operations puts on the incident.
                var published = commands.push(new PublishIncidentReportCommand(
                        event.workItemId().value(), event.runId().value()));
                if (!published.isSuccess()) {
                    span.fail();
                    throw new IllegalStateException(String.valueOf(published.getResponse()));
                }
                if (Boolean.TRUE.equals(published.getResponse())) {
                    return;
                }
                var response = commands.push(new DeliverChangeCommand(event.workItemId(), event.runId()));
                if (!response.isSuccess()) {
                    span.fail();
                    throw new IllegalStateException(String.valueOf(response.getResponse()));
                }
            }
        });
    }
}
