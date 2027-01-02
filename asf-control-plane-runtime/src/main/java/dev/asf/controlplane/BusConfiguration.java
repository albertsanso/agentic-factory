package dev.asf.controlplane;

import dev.asf.agentexecution.core.application.recordreviewedchange.RecordReviewedChangeCommandHandler;
import dev.asf.agentexecution.core.domain.port.ReviewedChanges;
import dev.asf.governance.core.application.stopautomaticmerging.StopAutomaticMergingCommandHandler;
import dev.asf.governance.core.application.resumeautomaticmerging.ResumeAutomaticMergingCommandHandler;
import dev.asf.governance.core.application.drawmergesample.DrawMergeSampleCommandHandler;
import dev.asf.governance.core.application.decidemergesample.DecideMergeSampleCommandHandler;
import dev.asf.governance.core.application.findautomaticmerging.FindAutomaticMergingQueryHandler;
import dev.asf.governance.core.application.findmergesample.FindMergeSampleQueryHandler;
import dev.asf.governance.core.application.findmergesamples.FindMergeSamplesQueryHandler;
import dev.asf.governance.core.application.findmergereviews.FindMergeReviewsQueryHandler;
import dev.asf.governance.core.application.decideautomaticmerge.DecideAutomaticMergeQueryHandler;
import dev.asf.governance.core.domain.port.AutomaticMergeSwitchRepository;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import java.security.SecureRandom;
import dev.asf.issuetracking.core.IssueCommentText;
import dev.asf.issuetracking.core.application.findunfinishedissues.FindUnfinishedIssuesQueryHandler;
import dev.asf.issuetracking.core.application.forgetfirstlooks.ForgetFirstLooksCommandHandler;
import dev.asf.issuetracking.core.application.lookatissues.LookAtIssuesCommandHandler;
import dev.asf.issuetracking.core.application.reportissue.ReportIssueCommandHandler;
import dev.asf.issuetracking.core.application.takeanswers.TakeAnswersCommandHandler;
import dev.asf.issuetracking.core.domain.port.IssueTracker;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository;
import dev.asf.issuetracking.core.domain.port.TrackerAccounts;
import dev.asf.workmanagement.api.IntentIntake;
import dev.asf.workmanagement.core.application.findissuework.FindIssueWorkQueryHandler;
import dev.asf.workmanagement.core.application.answerasrequester.AnswerAsRequesterCommandHandler;
import dev.asf.workmanagement.core.application.submitissueintent.SubmitIssueIntentCommandHandler;
import dev.asf.changedelivery.core.ReleaseReader;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.changedelivery.core.application.checkdeployments.CheckDeploymentsCommandHandler;
import dev.asf.changedelivery.core.application.reportdeployment.ReportDeploymentCommandHandler;
import dev.asf.changedelivery.core.application.finddeployments.FindDeploymentsQueryHandler;
import dev.asf.changedelivery.core.ReleaseTags;
import dev.asf.changedelivery.core.application.tagrelease.TagReleaseCommandHandler;
import dev.asf.changedelivery.core.AuditPackComposer;
import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import dev.asf.changedelivery.core.application.findauditpack.FindAuditPackQueryHandler;
import dev.asf.changedelivery.core.application.findauditpackfile.FindAuditPackFileQueryHandler;
import dev.asf.governance.api.ProvenanceRecords;
import dev.asf.changedelivery.core.domain.port.ReleaseDraftRepository;
import dev.asf.changedelivery.core.application.requestreleasedraft.RequestReleaseDraftCommandHandler;
import dev.asf.changedelivery.core.application.finishreleasedraft.FinishReleaseDraftCommandHandler;
import dev.asf.changedelivery.core.application.takereleasedraft.TakeReleaseDraftCommandHandler;
import dev.asf.agentexecution.core.application.findreleasenotes.FindReleaseNotesQueryHandler;
import dev.asf.changedelivery.core.application.findreleaserecord.FindReleaseRecordQueryHandler;
import dev.asf.changedelivery.core.application.findreleasesignoff.FindReleaseSignOffQueryHandler;
import dev.asf.changedelivery.core.ReleaseBuilds;
import dev.asf.changedelivery.core.ReleaseEvidence;
import dev.asf.changedelivery.core.application.statestatement.StateStatementCommandHandler;
import dev.asf.changedelivery.core.application.withdrawstatement.WithdrawStatementCommandHandler;
import dev.asf.changedelivery.core.application.submitrelease.SubmitReleaseCommandHandler;
import dev.asf.changedelivery.core.application.takebackrelease.TakeBackReleaseCommandHandler;
import dev.asf.changedelivery.core.application.deciderelease.DecideReleaseCommandHandler;
import dev.asf.changedelivery.core.application.findreleaseapprovals.FindReleaseApprovalsQueryHandler;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.changedelivery.core.application.preparerelease.PrepareReleaseCommandHandler;
import dev.asf.changedelivery.core.application.readrelease.ReadReleaseCommandHandler;
import dev.asf.changedelivery.core.application.changerelease.ChangeReleaseCommandHandler;
import dev.asf.changedelivery.core.application.cancelrelease.CancelReleaseCommandHandler;
import dev.asf.changedelivery.core.application.findreleases.FindReleasesQueryHandler;
import dev.asf.changedelivery.core.application.findrelease.FindReleaseQueryHandler;
import dev.asf.projectworkflow.core.application.findprojectrepositories.FindProjectRepositoriesQueryHandler;
import dev.asf.changedelivery.core.application.checkbranch.CheckBranchCommandHandler;
import dev.asf.changedelivery.core.domain.port.WatchedBranchRepository;
import dev.asf.changedelivery.core.DiagnosisPosting;
import dev.asf.changedelivery.core.application.finddiagnosability.FindDiagnosabilityQueryHandler;
import dev.asf.changedelivery.core.application.finddiagnosisbuild.FindDiagnosisBuildQueryHandler;
import dev.asf.changedelivery.core.application.findrepeatingdiagnoses.FindRepeatingDiagnosesQueryHandler;
import dev.asf.changedelivery.core.application.opendiagnosis.OpenDiagnosisCommandHandler;
import dev.asf.changedelivery.core.application.preparediagnosis.PrepareDiagnosisCommandHandler;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import java.util.Optional;
import dev.asf.workmanagement.core.application.createcampaign.CreateCampaignCommandHandler;
import dev.asf.workmanagement.core.application.changecampaign.ChangeCampaignCommandHandler;
import dev.asf.workmanagement.core.application.choosecampaigntargets.ChooseCampaignTargetsCommandHandler;
import dev.asf.workmanagement.core.application.searchcampaign.SearchCampaignCommandHandler;
import dev.asf.workmanagement.core.application.startcampaign.StartCampaignCommandHandler;
import dev.asf.workmanagement.core.application.stopcampaign.StopCampaignCommandHandler;
import dev.asf.workmanagement.core.application.resumecampaign.ResumeCampaignCommandHandler;
import dev.asf.workmanagement.core.application.endcampaign.EndCampaignCommandHandler;
import dev.asf.workmanagement.core.application.leaveoutrepository.LeaveOutRepositoryCommandHandler;
import dev.asf.workmanagement.core.application.advancecampaigns.AdvanceCampaignsCommandHandler;
import dev.asf.workmanagement.core.application.claimcampaignsearch.ClaimCampaignSearchCommandHandler;
import dev.asf.workmanagement.core.application.storecampaignsearch.StoreCampaignSearchCommandHandler;
import dev.asf.workmanagement.core.application.findcampaign.FindCampaignQueryHandler;
import dev.asf.workmanagement.core.application.findcampaigns.FindCampaignsQueryHandler;
import dev.asf.workmanagement.core.BriefRule;
import dev.asf.workmanagement.core.CampaignReader;
import dev.asf.workmanagement.core.CampaignStates;
import dev.asf.workmanagement.core.ConfiguredRepositories;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import dev.asf.workmanagement.core.Proposals;
import dev.asf.agentexecution.core.ExternalToolOffers;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.agentexecution.core.domain.port.ToolApprovers;
import dev.asf.toolgateway.api.ToolServers;
import dev.asf.agentexecution.core.application.observetoolserver.ObserveToolServerCommandHandler;
import dev.asf.agentexecution.core.application.approveexternaltool.ApproveExternalToolCommandHandler;
import dev.asf.agentexecution.core.application.withdrawexternaltool.WithdrawExternalToolCommandHandler;
import dev.asf.agentexecution.core.application.findexternaltools.FindExternalToolsQueryHandler;
import dev.asf.agentexecution.core.application.findtooldefinition.FindToolDefinitionQueryHandler;
import dev.asf.workmanagement.core.application.applyproposal.ApplyProposalCommandHandler;
import dev.asf.workmanagement.core.application.findoverview.FindOverviewQueryHandler;
import dev.asf.workmanagement.core.application.findproposalcandidates.FindProposalCandidatesQueryHandler;
import dev.asf.agentexecution.core.application.requestproposal.RequestProposalCommandHandler;
import dev.asf.agentexecution.core.application.findscopeproposal.FindScopeProposalQueryHandler;
import dev.asf.workmanagement.core.ScopeChanges;
import dev.asf.workmanagement.core.application.submitscopechange.SubmitScopeChangeCommandHandler;
import dev.asf.workmanagement.core.application.decidescopechange.DecideScopeChangeCommandHandler;
import dev.asf.workmanagement.core.application.findscopeimpact.FindScopeImpactQueryHandler;
import dev.asf.workmanagement.core.IterationClosing;
import dev.asf.workmanagement.core.application.closeiteration.CloseIterationCommandHandler;
import dev.asf.workmanagement.api.IterationApi;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.IterationReader;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.IterationEnds;
import dev.asf.workmanagement.core.application.findrunningiteration.FindRunningIterationQueryHandler;
import dev.asf.workmanagement.core.application.findscopeapprovals.FindScopeApprovalsQueryHandler;
import dev.asf.workmanagement.core.application.finddeliveryfigures.FindDeliveryFiguresQueryHandler;
import dev.asf.workmanagement.core.application.findfigurework.FindFigureWorkQueryHandler;
import dev.asf.workmanagement.core.application.finditeration.FindIterationQueryHandler;
import dev.asf.workmanagement.core.application.finditerations.FindIterationsQueryHandler;
import dev.asf.workmanagement.core.application.endoverdueiterations.EndOverdueIterationsCommandHandler;
import dev.asf.workmanagement.core.application.enditeration.EndIterationCommandHandler;
import dev.asf.workmanagement.core.application.startiteration.StartIterationCommandHandler;
import dev.asf.workmanagement.core.application.decidescope.DecideScopeCommandHandler;
import dev.asf.workmanagement.core.application.submitscope.SubmitScopeCommandHandler;
import dev.asf.workmanagement.core.application.changeiteration.ChangeIterationCommandHandler;
import dev.asf.workmanagement.core.application.planiteration.PlanIterationCommandHandler;
import dev.asf.preview.core.PreviewAdvance;
import dev.asf.preview.core.VersionChoice;
import dev.asf.preview.core.application.advancepreview.AdvancePreviewCommandHandler;
import dev.asf.preview.core.application.claimpreview.ClaimPreviewCommandHandler;
import dev.asf.preview.core.application.findpreview.FindPreviewQueryHandler;
import dev.asf.preview.core.application.renewpreview.RenewPreviewCommandHandler;
import dev.asf.preview.core.application.startpreview.StartPreviewCommandHandler;
import dev.asf.preview.core.application.stoppreview.StopPreviewCommandHandler;
import dev.asf.preview.core.application.openvisit.OpenVisitCommandHandler;
import dev.asf.preview.core.application.entervisit.EnterVisitCommandHandler;
import dev.asf.preview.core.application.routevisit.RouteVisitCommandHandler;
import dev.asf.preview.core.domain.port.VisitRepository;
import dev.asf.preview.core.domain.port.VisitorSessions;
import dev.asf.preview.core.domain.port.PreviewRepository;
import dev.asf.preview.core.domain.port.PreviewRules;
import dev.asf.projectworkflow.core.application.findmaysubmit.FindMaySubmitQueryHandler;
import dev.asf.workmanagement.core.application.writerequirement.WriteRequirementCommandHandler;
import dev.asf.workmanagement.core.application.writerequirementversion.WriteRequirementVersionCommandHandler;
import dev.asf.workmanagement.core.application.arrangerequirement.ArrangeRequirementCommandHandler;
import dev.asf.workmanagement.core.application.splitrequirement.SplitRequirementCommandHandler;
import dev.asf.workmanagement.core.application.startrequirement.StartRequirementCommandHandler;
import dev.asf.workmanagement.core.application.startdueslices.StartDueSlicesCommandHandler;
import dev.asf.workmanagement.core.application.recordcoverage.RecordCoverageCommandHandler;
import dev.asf.workmanagement.core.application.findrequirements.FindRequirementsQueryHandler;
import dev.asf.workmanagement.core.application.findrequirement.FindRequirementQueryHandler;
import dev.asf.workmanagement.core.ActiveIterations;
import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.EndedChanges;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.RequirementReader;
import dev.asf.workmanagement.core.RequirementRules;
import dev.asf.workmanagement.core.RequirementWorkStarter;
import dev.asf.workmanagement.core.domain.port.CoverageRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import dev.asf.agentexecution.api.AgentReleases;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.api.RunHistory;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.workmanagement.api.ReleaseTraces;
import dev.asf.changedelivery.api.ReleaseRecords;
import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.Diagnoses;
import dev.asf.agentexecution.core.Specifications;
import dev.asf.agentexecution.core.application.finddiagnosis.FindDiagnosisQueryHandler;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.TaskChanges;
import dev.asf.agentexecution.core.application.findplan.FindPlanQueryHandler;
import dev.asf.agentexecution.core.application.findstartingmerge.FindStartingMergeQueryHandler;
import dev.asf.agentexecution.core.application.mergenexttask.MergeNextTaskCommandHandler;
import dev.asf.agentexecution.core.application.requestmerge.RequestMergeCommandHandler;
import dev.asf.agentexecution.core.domain.port.TaskMergeRepository;
import dev.asf.agentexecution.core.application.admittoolcall.AdmitToolCallCommandHandler;
import dev.asf.agentexecution.core.application.cancelruns.CancelRunsCommandHandler;
import dev.asf.agentexecution.core.application.claimrun.ClaimRunCommandHandler;
import dev.asf.agentexecution.core.application.deleteexpiredtranscripts.DeleteExpiredTranscriptsCommandHandler;
import dev.asf.agentexecution.core.application.failexhaustedruns.FailExhaustedRunsCommandHandler;
import dev.asf.agentexecution.core.application.findagentcanaries.FindAgentCanariesQueryHandler;
import dev.asf.agentexecution.core.application.findagentreleases.FindAgentReleasesQueryHandler;
import dev.asf.agentexecution.core.application.findagentreports.FindAgentReportsQueryHandler;
import dev.asf.agentexecution.core.application.findagents.FindAgentsQueryHandler;
import dev.asf.agentexecution.core.application.findchanges.FindChangesQueryHandler;
import dev.asf.agentexecution.core.application.findcontextpacks.FindContextPacksQueryHandler;
import dev.asf.agentexecution.core.application.findimportedchanges.FindImportedChangesQueryHandler;
import dev.asf.agentexecution.core.application.findpreviouschanges.FindPreviousChangesQueryHandler;
import dev.asf.agentexecution.core.application.findruncost.FindRunCostQueryHandler;
import dev.asf.agentexecution.core.application.findrunhistory.FindRunHistoryQueryHandler;
import dev.asf.agentexecution.core.application.findrunmodel.FindRunModelQueryHandler;
import dev.asf.agentexecution.core.application.findruns.FindRunsQueryHandler;
import dev.asf.agentexecution.core.application.findrunstep.FindRunStepQueryHandler;
import dev.asf.agentexecution.core.application.findruntrace.FindRunTraceQueryHandler;
import dev.asf.agentexecution.core.domain.port.RunListing;
import dev.asf.agentexecution.core.domain.port.RunTraceReader;
import dev.asf.agentexecution.core.application.findspecifications.FindSpecificationsQueryHandler;
import dev.asf.agentexecution.core.application.findstageresults.FindStageResultsQueryHandler;
import dev.asf.agentexecution.core.application.findstartingchange.FindStartingChangeQueryHandler;
import dev.asf.agentexecution.core.application.findtokengrant.FindTokenGrantQueryHandler;
import dev.asf.agentexecution.core.application.findtranscript.FindTranscriptQueryHandler;
import dev.asf.agentexecution.core.application.findtranscriptattempt.FindTranscriptAttemptQueryHandler;
import dev.asf.agentexecution.core.application.findusage.FindUsageQueryHandler;
import dev.asf.agentexecution.core.application.findworkitemcost.FindWorkItemCostQueryHandler;
import dev.asf.agentexecution.core.application.findworkitemcosts.FindWorkItemCostsQueryHandler;
import dev.asf.agentexecution.core.application.finishrun.FinishRunCommandHandler;
import dev.asf.agentexecution.core.application.finishtoolcall.FinishToolCallCommandHandler;
import dev.asf.agentexecution.core.application.importchange.ImportChangeCommandHandler;
import dev.asf.agentexecution.core.application.openworkspace.OpenWorkspaceCommandHandler;
import dev.asf.agentexecution.core.application.publishagentversions.PublishAgentVersionsCommandHandler;
import dev.asf.agentexecution.core.application.recordcontextpack.RecordContextPackCommandHandler;
import dev.asf.agentexecution.core.application.recordegress.RecordEgressCommandHandler;
import dev.asf.agentexecution.core.application.recordmodelcall.RecordModelCallCommandHandler;
import dev.asf.agentexecution.core.application.recordtranscriptread.RecordTranscriptReadCommandHandler;
import dev.asf.agentexecution.core.application.recordworkitemend.RecordWorkItemEndCommandHandler;
import dev.asf.agentexecution.core.ReleaseRule;
import dev.asf.agentexecution.core.application.judgecanaries.JudgeCanariesCommandHandler;
import dev.asf.agentexecution.core.application.markroundsused.MarkRoundsUsedCommandHandler;
import dev.asf.agentexecution.core.application.startcanary.StartCanaryCommandHandler;
import dev.asf.agentexecution.core.application.withdrawcanary.WithdrawCanaryCommandHandler;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.application.releaseagentversion.ReleaseAgentVersionCommandHandler;
import dev.asf.agentexecution.core.application.removesandboxes.RemoveSandboxesCommandHandler;
import dev.asf.agentexecution.core.application.renewlease.RenewLeaseCommandHandler;
import dev.asf.agentexecution.core.application.requestrun.RequestRunCommandHandler;
import dev.asf.agentexecution.core.application.requesttrial.RequestTrialCommandHandler;
import dev.asf.agentexecution.core.application.sweeptoolcalls.SweepToolCallsCommandHandler;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.application.publishagentversion.PublishAgentVersionCommandHandler;
import dev.asf.agentexecution.core.application.approveagentversion.ApproveAgentVersionCommandHandler;
import dev.asf.agentexecution.core.application.declineagentversion.DeclineAgentVersionCommandHandler;
import dev.asf.agentexecution.core.application.findagentversion.FindAgentVersionQueryHandler;
import dev.asf.agentexecution.core.application.findversionrefusal.FindVersionRefusalQueryHandler;
import dev.asf.agentexecution.core.application.checkagentversion.CheckAgentVersionQueryHandler;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import dev.asf.agentexecution.core.domain.port.Operators;
import dev.asf.agentexecution.core.VersionScores;
import dev.asf.agentexecution.core.application.findversionsinuse.FindVersionsInUseQueryHandler;
import dev.asf.agentexecution.core.application.findagentrole.FindAgentRoleQueryHandler;
import dev.asf.agentexecution.core.application.findcanarycomparison.FindCanaryComparisonQueryHandler;
import dev.asf.agentexecution.core.application.findagentdecisions.FindAgentDecisionsQueryHandler;
import dev.asf.quality.core.EvaluationRule;
import dev.asf.quality.core.application.findscore.FindScoreQueryHandler;
import dev.asf.quality.core.application.findevaluationrefusal.FindEvaluationRefusalQueryHandler;
import dev.asf.workmanagement.api.WorkOutcomes;
import dev.asf.agentexecution.core.VersionDrafts;
import dev.asf.agentexecution.core.domain.port.ContextPackRepository;
import dev.asf.agentexecution.core.domain.port.EgressRequestRepository;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.agentexecution.core.domain.port.RunHistoryReader;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.Replays;
import dev.asf.agentexecution.core.Replayability;
import dev.asf.agentexecution.core.application.requestreplay.RequestReplayCommandHandler;
import dev.asf.agentexecution.core.application.stopreplay.StopReplayCommandHandler;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.agentexecution.core.domain.port.SandboxRemovalRepository;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.agentexecution.core.domain.port.TranscriptRepository;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.core.FactoryAddress;
import dev.asf.changedelivery.core.BuildJudge;
import dev.asf.changedelivery.core.ReviewPosting;
import dev.asf.changedelivery.core.application.findbuildfailures.FindBuildFailuresQueryHandler;
import dev.asf.changedelivery.core.application.forgetbuilds.ForgetBuildsCommandHandler;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import dev.asf.changedelivery.core.application.checkpullrequest.CheckPullRequestCommandHandler;
import dev.asf.changedelivery.core.application.deliverchange.DeliverChangeCommandHandler;
import dev.asf.changedelivery.core.application.findauthors.FindAuthorsQueryHandler;
import dev.asf.changedelivery.core.application.findbranchchange.FindBranchChangeQueryHandler;
import dev.asf.changedelivery.core.application.findbranchhead.FindBranchHeadQueryHandler;
import dev.asf.changedelivery.core.application.findbycommit.FindByCommitQueryHandler;
import dev.asf.changedelivery.core.application.finddelivers.FindDeliversQueryHandler;
import dev.asf.changedelivery.core.application.findfollowed.FindFollowedQueryHandler;
import dev.asf.changedelivery.core.application.findnameschecks.FindNamesChecksQueryHandler;
import dev.asf.changedelivery.core.application.findpullrequest.FindPullRequestQueryHandler;
import dev.asf.changedelivery.core.application.findpullrequestends.FindPullRequestEndsQueryHandler;
import dev.asf.changedelivery.core.application.findreview.FindReviewQueryHandler;
import dev.asf.changedelivery.core.application.findreviewability.FindReviewabilityQueryHandler;
import dev.asf.changedelivery.core.application.importpullrequest.ImportPullRequestCommandHandler;
import dev.asf.changedelivery.core.application.openreview.OpenReviewCommandHandler;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommandHandler;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.Workspace;
import dev.asf.controlplane.AgentConfiguration.PricedModels;
import dev.asf.execution.api.SandboxApi;
import dev.asf.channels.core.NoticeKeeper;
import dev.asf.channels.core.NoticeText;
import dev.asf.channels.core.application.advancenotice.AdvanceNoticeCommandHandler;
import dev.asf.channels.core.application.claimnotice.ClaimNoticeCommandHandler;
import dev.asf.channels.core.application.decide.DecideCommandHandler;
import dev.asf.channels.core.application.opendecision.OpenDecisionQueryHandler;
import dev.asf.channels.core.application.recordnotice.RecordNoticeCommandHandler;
import dev.asf.channels.core.application.renewnotice.RenewNoticeCommandHandler;
import dev.asf.channels.core.domain.port.Contacts;
import dev.asf.channels.core.domain.port.NoticeRepository;
import dev.asf.governance.api.GateDecisions;
import dev.asf.governance.api.GateRecords;
import dev.asf.governance.api.RiskTiers;
import dev.asf.governance.api.WorkHistory;
import dev.asf.governance.core.GateReader;
import dev.asf.governance.core.PolicyComparer;
import dev.asf.governance.core.ProjectBudgets;
import dev.asf.governance.core.ProvenanceComposer;
import dev.asf.governance.core.RiskAssessor;
import dev.asf.governance.core.application.activatepolicy.ActivatePolicyCommandHandler;
import dev.asf.governance.core.application.approvegate.ApproveGateCommandHandler;
import dev.asf.governance.core.application.checkgateaccess.CheckGateAccessQueryHandler;
import dev.asf.governance.core.application.findgatedeciders.FindGateDecidersQueryHandler;
import dev.asf.governance.core.application.findgateoutline.FindGateOutlineQueryHandler;
import dev.asf.governance.core.application.assessrisk.AssessRiskCommandHandler;
import dev.asf.governance.core.application.checkbudget.CheckBudgetCommandHandler;
import dev.asf.governance.core.application.findauditentries.FindAuditEntriesQueryHandler;
import dev.asf.governance.core.application.findbudget.FindBudgetQueryHandler;
import dev.asf.governance.core.application.findrunbudget.FindRunBudgetQueryHandler;
import dev.asf.governance.core.application.finddecidablegates.FindDecidableGatesQueryHandler;
import dev.asf.governance.core.application.findendedwork.FindEndedWorkQueryHandler;
import dev.asf.governance.core.application.findgate.FindGateQueryHandler;
import dev.asf.governance.core.application.findgaterecord.FindGateRecordQueryHandler;
import dev.asf.governance.core.application.findopengate.FindOpenGateQueryHandler;
import dev.asf.governance.core.application.findlastblocked.FindLastBlockedQueryHandler;
import dev.asf.governance.core.application.findpolicies.FindPoliciesQueryHandler;
import dev.asf.governance.core.application.findpolicy.FindPolicyQueryHandler;
import dev.asf.governance.core.application.findpolicyactivations.FindPolicyActivationsQueryHandler;
import dev.asf.governance.core.application.findpolicycomparison.FindPolicyComparisonQueryHandler;
import dev.asf.governance.core.application.findprovenance.FindProvenanceQueryHandler;
import dev.asf.governance.core.application.findprovenancebycommit.FindProvenanceByCommitQueryHandler;
import dev.asf.governance.core.application.findreworkrounds.FindReworkRoundsQueryHandler;
import dev.asf.governance.core.application.findworkends.FindWorkEndsQueryHandler;
import dev.asf.workmanagement.core.application.findreleasetraces.FindReleaseTracesQueryHandler;
import dev.asf.workmanagement.core.application.findworkoutcomes.FindWorkOutcomesQueryHandler;
import dev.asf.governance.core.application.findreturnedwork.FindReturnedWorkQueryHandler;
import dev.asf.governance.core.application.findrisk.FindRiskQueryHandler;
import dev.asf.governance.core.application.findtiers.FindTiersQueryHandler;
import dev.asf.governance.core.application.findworkitemgates.FindWorkItemGatesQueryHandler;
import dev.asf.governance.core.application.findworkitemofgate.FindWorkItemOfGateQueryHandler;
import dev.asf.governance.core.application.findworkitemspecifications.FindWorkItemSpecificationsQueryHandler;
import dev.asf.governance.core.application.opengate.OpenGateCommandHandler;
import dev.asf.governance.core.application.publishpolicies.PublishPoliciesCommandHandler;
import dev.asf.governance.core.application.recordauditentry.RecordAuditEntryCommandHandler;
import dev.asf.governance.core.application.requestgatechanges.RequestGateChangesCommandHandler;
import dev.asf.governance.core.application.setbudget.SetBudgetCommandHandler;
import dev.asf.governance.core.application.withdrawgates.WithdrawGatesCommandHandler;
import dev.asf.governance.core.domain.model.BudgetAmounts;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.governance.core.domain.port.BudgetRepository;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.governance.core.domain.port.PolicyEngine;
import dev.asf.governance.core.domain.port.PolicyRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.knowledge.api.ArtifactTypes;
import dev.asf.knowledge.core.application.findartifact.FindArtifactQueryHandler;
import dev.asf.knowledge.core.application.findartifacttype.FindArtifactTypeQueryHandler;
import dev.asf.knowledge.core.application.findartifactversions.FindArtifactVersionsQueryHandler;
import dev.asf.knowledge.core.application.findlatestartifact.FindLatestArtifactQueryHandler;
import dev.asf.knowledge.core.application.findstageartifacts.FindStageArtifactsQueryHandler;
import dev.asf.knowledge.core.application.findworkitemartifacts.FindWorkItemArtifactsQueryHandler;
import dev.asf.knowledge.core.application.findrunartifacts.FindRunArtifactsQueryHandler;
import dev.asf.knowledge.core.application.findworkitemrecords.FindWorkItemRecordsQueryHandler;
import dev.asf.knowledge.core.application.publishartifacttypes.PublishArtifactTypesCommandHandler;
import dev.asf.knowledge.core.application.storeartifact.StoreArtifactCommandHandler;
import dev.asf.knowledge.core.domain.port.ArtifactContent;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import dev.asf.knowledge.core.domain.port.ArtifactTypeRepository;
import dev.asf.orchestrator.core.application.chooseaction.ChooseActionQueryHandler;
import dev.asf.orchestrator.core.application.composeinstructions.ComposeInstructionsQueryHandler;
import dev.asf.platform.portal.PortalFiles;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.projectworkflow.core.ProjectAccessPolicy;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.governance.core.application.findactivepolicy.FindActivePolicyQueryHandler;
import dev.asf.projectworkflow.core.ProjectChecks;
import dev.asf.projectworkflow.core.ProjectReader;
import dev.asf.projectworkflow.core.TemplateReader;
import dev.asf.projectworkflow.core.domain.port.ProjectDraftRepository;
import dev.asf.projectworkflow.core.application.setupproject.SetUpProjectCommandHandler;
import dev.asf.projectworkflow.core.application.changeproject.ChangeProjectCommandHandler;
import dev.asf.projectworkflow.core.application.saveprojectdraft.SaveProjectDraftCommandHandler;
import dev.asf.projectworkflow.core.application.deleteprojectdraft.DeleteProjectDraftCommandHandler;
import dev.asf.projectworkflow.core.application.checkproject.CheckProjectQueryHandler;
import dev.asf.projectworkflow.core.application.findproject.FindProjectQueryHandler;
import dev.asf.projectworkflow.core.application.findprojects.FindProjectsQueryHandler;
import dev.asf.projectworkflow.core.application.findpeople.FindPeopleQueryHandler;
import dev.asf.projectworkflow.core.application.findprojectdraft.FindProjectDraftQueryHandler;
import dev.asf.projectworkflow.core.application.findworkflowtemplates.FindWorkflowTemplatesQueryHandler;
import dev.asf.projectworkflow.core.application.findapproverroles.FindApproverRolesQueryHandler;
import dev.asf.orchestrator.core.application.walkworkflow.WalkWorkflowQueryHandler;
import dev.asf.projectworkflow.core.application.findcurrentworkflow.FindCurrentWorkflowQueryHandler;
import dev.asf.projectworkflow.core.AgentRoles;
import dev.asf.projectworkflow.core.DraftChecks;
import dev.asf.workmanagement.core.application.findrecentwork.FindRecentWorkQueryHandler;
import dev.asf.governance.core.application.findrecordedrisks.FindRecordedRisksQueryHandler;
import dev.asf.agentexecution.core.application.findrolecosts.FindRoleCostsQueryHandler;
import dev.asf.projectworkflow.core.ChoosableVersions;
import dev.asf.projectworkflow.core.WorkflowVersionReader;
import dev.asf.projectworkflow.core.application.publishworkflowdraft.PublishWorkflowDraftCommandHandler;
import dev.asf.projectworkflow.core.application.retireworkflowversion.RetireWorkflowVersionCommandHandler;
import dev.asf.projectworkflow.core.application.settleworkflow.SettleWorkflowCommandHandler;
import dev.asf.projectworkflow.core.application.findworkflowversion.FindWorkflowVersionQueryHandler;
import dev.asf.projectworkflow.core.application.findworkflowversions.FindWorkflowVersionsQueryHandler;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublications;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublicationRepository;
import dev.asf.projectworkflow.core.application.checkworkflowdraft.CheckWorkflowDraftQueryHandler;
import dev.asf.projectworkflow.core.application.deleteworkflowdraft.DeleteWorkflowDraftCommandHandler;
import dev.asf.projectworkflow.core.application.findworkflowdraft.FindWorkflowDraftQueryHandler;
import dev.asf.projectworkflow.core.application.findworkflowdrafts.FindWorkflowDraftsQueryHandler;
import dev.asf.projectworkflow.core.application.saveworkflowdraft.SaveWorkflowDraftCommandHandler;
import dev.asf.projectworkflow.core.domain.port.WorkflowDraftRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowText;
import dev.asf.projectworkflow.core.application.findprojectaccess.FindProjectAccessQueryHandler;
import dev.asf.projectworkflow.core.application.findprojectofrepository.FindProjectOfRepositoryQueryHandler;
import dev.asf.projectworkflow.core.application.findprojectoutline.FindProjectOutlineQueryHandler;
import dev.asf.projectworkflow.core.application.findriskclassesinuse.FindRiskClassesInUseQueryHandler;
import dev.asf.projectworkflow.core.application.findworkflow.FindWorkflowQueryHandler;
import dev.asf.projectworkflow.core.application.findautomaticmergefit.FindAutomaticMergeFitQueryHandler;
import dev.asf.projectworkflow.core.application.publishworkflows.PublishWorkflowsCommandHandler;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.quality.api.AgentEvaluations;
import dev.asf.quality.api.CoverageSupport;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.quality.core.EvaluationReports;
import dev.asf.quality.core.RepositoryFind;
import dev.asf.quality.core.application.searchrepository.SearchRepositoryQueryHandler;
import dev.asf.quality.core.SandboxCleanup;
import dev.asf.quality.core.SuiteCatalogue;
import dev.asf.quality.core.TrialGrader;
import dev.asf.quality.core.VerificationHistory;
import dev.asf.quality.core.Verifier;
import dev.asf.quality.core.application.acceptfinding.AcceptFindingCommandHandler;
import dev.asf.quality.core.application.claimtrialgrading.ClaimTrialGradingCommandHandler;
import dev.asf.quality.core.application.claimverification.ClaimVerificationCommandHandler;
import dev.asf.quality.core.application.endevaluations.EndEvaluationsCommandHandler;
import dev.asf.quality.core.application.evaluateverification.EvaluateVerificationCommandHandler;
import dev.asf.quality.core.application.findcoveragesupport.FindCoverageSupportQueryHandler;
import dev.asf.quality.core.application.findendtoendsupport.FindEndToEndSupportQueryHandler;
import dev.asf.quality.core.application.findevaluation.FindEvaluationQueryHandler;
import dev.asf.quality.core.application.findevaluations.FindEvaluationsQueryHandler;
import dev.asf.quality.core.application.findlatestverifications.FindLatestVerificationsQueryHandler;
import dev.asf.quality.core.application.findstanding.FindStandingQueryHandler;
import dev.asf.quality.core.application.findverifications.FindVerificationsQueryHandler;
import dev.asf.quality.core.application.gradetrial.GradeTrialCommandHandler;
import dev.asf.quality.core.application.publishsuiteversions.PublishSuiteVersionsCommandHandler;
import dev.asf.quality.core.application.recordtrialend.RecordTrialEndCommandHandler;
import dev.asf.quality.core.application.removechecksandboxes.RemoveCheckSandboxesCommandHandler;
import dev.asf.quality.core.application.renewtrialgrading.RenewTrialGradingCommandHandler;
import dev.asf.quality.core.application.renewverification.RenewVerificationCommandHandler;
import dev.asf.quality.core.application.requestevaluation.RequestEvaluationCommandHandler;
import dev.asf.quality.core.application.requestverification.RequestVerificationCommandHandler;
import dev.asf.quality.core.application.starttrials.StartTrialsCommandHandler;
import dev.asf.quality.core.application.stopevaluation.StopEvaluationCommandHandler;
import dev.asf.quality.core.application.withdrawverifications.WithdrawVerificationsCommandHandler;
import dev.asf.quality.core.domain.port.AcceptedFindingRepository;
import dev.asf.quality.core.domain.port.CoverageRules;
import dev.asf.quality.core.domain.port.EndToEndRules;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import dev.asf.quality.core.domain.port.SecurityApprovers;
import dev.asf.quality.core.domain.port.SuiteVersions;
import dev.asf.quality.core.domain.port.TrialStages;
import dev.asf.quality.core.domain.port.VerificationRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.core.application.answerworkitem.AnswerWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.awaitapproval.AwaitApprovalCommandHandler;
import dev.asf.workmanagement.core.application.awaitdelivery.AwaitDeliveryCommandHandler;
import dev.asf.workmanagement.core.application.awaitreview.AwaitReviewCommandHandler;
import dev.asf.workmanagement.core.application.blockinreview.BlockInReviewCommandHandler;
import dev.asf.workmanagement.core.application.blockworkitem.BlockWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.cancelworkitem.CancelWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.closeworkitem.CloseWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.completeworkitem.CompleteWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.countworkitems.CountWorkItemsQueryHandler;
import dev.asf.workmanagement.api.TaskApi;
import dev.asf.workmanagement.core.TaskPlans;
import dev.asf.workmanagement.core.application.enterstage.EnterStageCommandHandler;
import dev.asf.workmanagement.core.application.entertasks.EnterTasksCommandHandler;
import dev.asf.workmanagement.core.application.findtaskpass.FindTaskPassQueryHandler;
import dev.asf.workmanagement.core.application.findtasks.FindTasksQueryHandler;
import dev.asf.workmanagement.core.application.recordtaskoutcome.RecordTaskOutcomeCommandHandler;
import dev.asf.workmanagement.core.domain.port.TaskPlanRepository;
import dev.asf.workmanagement.core.application.findrepositories.FindRepositoriesQueryHandler;
import dev.asf.workmanagement.core.application.findsimilarwork.FindSimilarWorkQueryHandler;
import dev.asf.workmanagement.core.application.findworkitem.FindWorkItemQueryHandler;
import dev.asf.workmanagement.core.application.findworkitembrief.FindWorkItemBriefQueryHandler;
import dev.asf.workmanagement.core.application.findworkitemprogress.FindWorkItemProgressQueryHandler;
import dev.asf.workmanagement.core.application.findworkitems.FindWorkItemsQueryHandler;
import dev.asf.workmanagement.core.application.mergeworkitem.MergeWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.pauseworkitem.PauseWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.requestchanges.RequestChangesCommandHandler;
import dev.asf.workmanagement.core.application.requestdiagnosis.RequestDiagnosisCommandHandler;
import dev.asf.workmanagement.core.application.requestreview.RequestReviewCommandHandler;
import dev.asf.workmanagement.core.application.requesttests.RequestTestsCommandHandler;
import dev.asf.workmanagement.core.application.resumeworkitem.ResumeWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.retryworkitem.RetryWorkItemCommandHandler;
import dev.asf.workmanagement.core.application.revisework.ReviseWorkCommandHandler;
import dev.asf.workmanagement.core.application.rework.ReworkCommandHandler;
import dev.asf.workmanagement.core.application.submitintent.SubmitIntentCommandHandler;
import dev.asf.workmanagement.core.domain.port.OpenWorkList;
import dev.asf.workmanagement.core.domain.port.WorkItemCounts;
import dev.asf.workmanagement.core.domain.port.WorkFigures;
import dev.asf.workmanagement.core.domain.port.WorkItemList;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.albertsanso.commons.query.SynchronousQueryBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/**
 * Registers every handler of the contexts in this process. A message without a handler here fails when pushed.
 *
 * <p>Handlers that use another context get its interface lazily: the adapter behind it needs these buses.
 */
@Configuration
class BusConfiguration {

    /** Fails, so that the process does not start, if one of the two is not above zero. */
    @Bean
    BudgetAmounts defaultBudgets(
            @Value("${asf.budget.work-item-usd}") BigDecimal workItemUsd,
            @Value("${asf.budget.run-usd}") BigDecimal runUsd) {
        return new BudgetAmounts(workItemUsd, runUsd);
    }

    @Bean
    CommandBus commandBus(
            CampaignRepository campaigns,
            CampaignStates campaignStates,
            ConfiguredRepositories configuredRepositories,
            BriefRule campaignBriefRule,
            CampaignSettings campaignSettings,
            NoticeRepository notices,
            NoticeKeeper noticeKeeper,
            Contacts chatContacts,
            @Lazy GateDecisions gateDecisions,
            PreviewRepository previews,
            VisitRepository visits,
            @Lazy VisitorSessions visitorSessions,
            PreviewRules previewRules,
            PreviewAddressSettings previewAddresses,
            @Lazy VersionChoice versionChoice,
            @Lazy PreviewAdvance previewAdvance,
            @Value("${asf.preview.lifetime}") Duration previewLifetime,
            @Value("${asf.preview.max}") int maxPreviews,
            @Value("${asf.preview.lease}") Duration previewLease,
            WorkItemRepository workItems,
            IssueTracker issueTracker,
            TrackedIssueRepository trackedIssues,
            TrackerAccounts trackerAccounts,
            IssueCommentText issueCommentText,
            @Lazy IntentIntake intentIntake,
            ArtifactRepository artifacts,
            ArtifactTypeRepository artifactTypes,
            ExternalTools externalTools,
            ToolServers toolServers,
            ExternalToolOffers externalToolOffers,
            ToolApprovers toolApprovers,
            Operators operators,
            RunRepository runs,
            Replays replays,
            RunTraceReader runTraces,
            RunTimeline timeline,
            ModelCallRepository modelCalls,
            TranscriptRepository transcripts,
            TranscriptRetention retention,
            ToolCallRepository toolCalls,
            AgentVersionRepository agentVersions,
            PublishedVersions publishedVersions,
            AgentPinRepository agentPins,
            ReleasedVersions releases,
            AgentCanaries agentCanaries,
            CanaryRules canaryRules,
            PricedModels pricedModels,
            VersionDrafts versionDrafts,
            @Lazy ArtifactTypes artifactTypeApi,
            @Lazy ArtifactStore artifactStore,
            SandboxApi sandboxes,
            SandboxRemovalRepository sandboxRemovals,
            EgressRequestRepository egressRequests,
            ContextPackRepository contextPacks,
            Clock clock,
            BudgetRepository budgets,
            @Lazy RunCosts costs,
            @Lazy WorkItemApi workItemApi,
            BudgetAmounts defaultBudgets,
            WorkflowDefinitionRepository definitions,
            ProjectRepository projects,
            ProjectDraftRepository projectDrafts,
            WorkflowDraftRepository workflowDrafts,
            DraftChecks draftChecks,
            WorkflowPublications workflowPublications,
            WorkflowPublicationRepository publications,
            ChoosableVersions choosableVersions,
            ProjectChecks projectChecks,
            People people,
            @Lazy Projects projectApi,
            @Lazy Workflows workflows,
            RiskAssessmentRepository assessments,
            @Lazy StageResults stageResults,
            RiskAssessor riskAssessor,
            PolicyRepository policies,
            PolicyEngine policyEngine,
            GateRepository gates,
            AuditEntryRepository auditEntries,
            Approvers approvers,
            dev.asf.operations.core.domain.port.DeploymentCheckRepository deploymentChecks,
            @Lazy dev.asf.governance.api.GateApi gateApi,
            @Lazy dev.asf.operations.core.domain.port.ProductionWorkflows productionWorkflows,
            dev.asf.operations.core.domain.port.RunbookRepository runbooks,
            dev.asf.operations.core.domain.port.IncidentRepository incidents,
            dev.asf.operations.core.domain.port.RepositoryNames operationsRepositories,
            @Lazy dev.asf.workmanagement.api.IncidentWork incidentWork,
            @Value("${asf.incidents.max-open:5}") int maxOpenIncidents,
            dev.asf.operations.core.domain.port.TelemetryTargets telemetryTargets,
            dev.asf.operations.core.domain.port.Telemetry telemetry,
            ChangeSetRepository changeSets,
            BuildFailureRepository buildFailures,
            DiagnosisRepository diagnoses,
            WatchedBranchRepository watchedBranches,
            @Lazy ProvenanceRecords provenanceRecords,
            ReleaseRepository releaseRepository,
            DeploymentRepository deploymentRepository,
            AuditPackRepository auditPacks,
            ReleaseDraftRepository releaseDrafts,
            @Lazy ReleaseTraces releaseTraces,
            ReviewRepository reviews,
            DeliveryTargets deliveryTargets,
            SourceHost sourceHost,
            Workspace workspace,
            @Lazy GateRecords gateRecords,
            @Lazy ChangeDeliveryApi changeDelivery,
            @Lazy RunApi runApi,
            @Lazy VerificationRecords verificationRecords,
            @Lazy CoverageSupport coverageSupport,
            VerificationRepository verifications,
            AcceptedFindingRepository acceptedFindings,
            SecurityApprovers securityApprovers,
            @Lazy Verifier verifier,
            @Lazy SandboxCleanup sandboxCleanup,
            @Lazy VerificationHistory verificationHistory,
            @Value("${asf.verification.lease}") Duration verificationLease,
            @Value("${asf.verification.retry-delay}") Duration verificationRetryDelay,
            @Value("${asf.feedback.max-chars}") int feedbackMaxChars,
            @Value("${asf.public-url:}") String publicUrl,
            PortalFiles portal,
            EvaluationRepository evaluations,
            SuiteVersions suiteVersions,
            SuiteCatalogue suites,
            @Lazy AgentReleases agentReleases,
            @Lazy AgentEvaluations agentEvaluations,
            @Lazy TrialStages trialStages,
            @Lazy TrialGrader trialGrader,
            TaskPlanRepository taskPlans,
            RequirementRepository requirements,
            CoverageRepository criterionCoverage,
            dev.asf.workmanagement.core.domain.port.ProductionRepository productionRepository,
            PlanningTransactions planning,
            PlannedProjects plannedProjects,
            Backlogs backlogs,
            RequirementRules requirementRules,
            RequirementWorkStarter requirementWork,
            IterationRepository iterations,
            IterationPlans iterationPlans,
            IterationEnds iterationEnds,
            IterationClosing iterationClosing,
            ScopeChanges scopeChanges,
            Proposals proposals,
            @Lazy IterationApi iterationApi,
            TaskMergeRepository taskMerges,
            @Value("${asf.task-merges.lease}") Duration mergeLease,
            @Value("${asf.task-merges.retry-delay}") Duration mergeRetryDelay,
            @Value("${asf.task-merges.max-attempts}") int mergeMaxAttempts,
            @Value("${asf.run-lease}") Duration lease,
            @Value("${asf.run-max-attempts}") int maxAttempts,
            AutomaticMergeSwitchRepository mergeSwitches,
            MergeSampleRepository mergeSamples,
            @Lazy dev.asf.governance.api.AutomaticMerges automaticMerges,
            ReviewedChanges reviewedChanges,
            AgentPinRepository reviewPins,
            @Lazy Workflows reviewWorkflows) {
        var cleaner = new SandboxCleaner(sandboxes, sandboxRemovals, egressRequests);
        var stageReports = new StageReports(artifactStore);
        var runArtifacts = new RunArtifacts(artifactStore);
        var specifications = new Specifications(artifactStore, agentVersions, workItemApi);
        var releaseRule = new ReleaseRule(publishedVersions, releases, agentEvaluations);
        return new SynchronousCommandBus(List.of(
                new CreateCampaignCommandHandler(
                        campaigns, configuredRepositories, clock, campaignSettings.defaultLimits()),
                new ChangeCampaignCommandHandler(campaigns),
                new ChooseCampaignTargetsCommandHandler(campaigns),
                new SearchCampaignCommandHandler(campaigns, configuredRepositories),
                new StartCampaignCommandHandler(campaigns, configuredRepositories, projectApi, clock),
                new StopCampaignCommandHandler(campaigns, campaignStates),
                new ResumeCampaignCommandHandler(campaigns, campaignStates),
                new EndCampaignCommandHandler(campaigns, workItems),
                new LeaveOutRepositoryCommandHandler(campaigns),
                new AdvanceCampaignsCommandHandler(
                        campaigns, campaignStates, workItems, projectApi, configuredRepositories, campaignBriefRule,
                        clock),
                new ClaimCampaignSearchCommandHandler(campaigns, campaignSettings.searchLease(), clock),
                new StoreCampaignSearchCommandHandler(
                        campaigns, campaignSettings.searchRetryDelay(),
                        ClaimCampaignSearchCommandHandler.MAX_ATTEMPTS, clock),
                new PublishArtifactTypesCommandHandler(artifactTypes),
                new StoreArtifactCommandHandler(artifacts, artifactTypes),
                new PublishWorkflowsCommandHandler(definitions),
                new SetUpProjectCommandHandler(projects, projectChecks, people),
                new ChangeProjectCommandHandler(projects, projectChecks, people, iterationApi),
                new SaveProjectDraftCommandHandler(projectDrafts, clock),
                new SaveWorkflowDraftCommandHandler(workflowDrafts, definitions, clock),
                new PublishWorkflowDraftCommandHandler(
                        workflowDrafts, definitions, draftChecks, projects, people, iterationApi,
                        workflowPublications, clock),
                new RetireWorkflowVersionCommandHandler(
                        publications, definitions, projects, workflowPublications, clock),
                new SettleWorkflowCommandHandler(projects, choosableVersions, projectChecks, iterationApi),
                new DeleteWorkflowDraftCommandHandler(workflowDrafts),
                new DeleteProjectDraftCommandHandler(projectDrafts),
                new SubmitIntentCommandHandler(workItems, sandboxes, projectApi, clock),
                new RequestReviewCommandHandler(workItems, changeDelivery, projectApi, workflows, clock),
                new RequestDiagnosisCommandHandler(workItems, changeDelivery, projectApi, workflows, clock),
                new dev.asf.workmanagement.core.application.requestincidentanalysis
                        .RequestIncidentAnalysisCommandHandler(workItems, projectApi, workflows, clock),
                new RequestTestsCommandHandler(workItems, sandboxes, projectApi, workflows, coverageSupport, clock),
                new WriteRequirementCommandHandler(
                        requirements, planning, plannedProjects, backlogs, requirementRules, clock),
                new WriteRequirementVersionCommandHandler(
                        requirements, planning, plannedProjects, backlogs, requirementRules, clock),
                new ArrangeRequirementCommandHandler(
                        requirements, planning, plannedProjects, backlogs, requirementRules, requirementWork),
                new SplitRequirementCommandHandler(
                        requirements, planning, plannedProjects, backlogs, iterationPlans),
                new StartRequirementCommandHandler(
                        requirements, planning, plannedProjects, backlogs, requirementWork, sandboxes),
                new StartDueSlicesCommandHandler(workItems, planning, plannedProjects, requirementWork),
                new PlanIterationCommandHandler(iterations, planning, plannedProjects),
                new ChangeIterationCommandHandler(iterations, planning, plannedProjects, backlogs, iterationPlans),
                new SubmitScopeCommandHandler(iterations, planning, plannedProjects, backlogs, iterationPlans, clock),
                new DecideScopeCommandHandler(iterations, planning, plannedProjects, backlogs, iterationPlans, clock),
                new StartIterationCommandHandler(
                        iterations, requirements, planning, plannedProjects, backlogs, iterationPlans, requirementWork,
                        clock),
                new EndIterationCommandHandler(iterationEnds, planning, plannedProjects, iterationPlans),
                new dev.asf.workmanagement.core.application.requestproposal.RequestProposalCommandHandler(
                        iterations, planning, plannedProjects, backlogs, iterationPlans, proposals),
                new ApplyProposalCommandHandler(iterations, planning, backlogs, proposals),
                new SubmitScopeChangeCommandHandler(
                        iterations, planning, plannedProjects, backlogs, iterationPlans, scopeChanges, clock),
                new DecideScopeChangeCommandHandler(
                        iterations, planning, plannedProjects, backlogs, iterationPlans, scopeChanges, clock),
                new CloseIterationCommandHandler(
                        planning, plannedProjects, backlogs, iterationPlans, iterationClosing),
                new EndOverdueIterationsCommandHandler(iterations, iterationEnds, planning, clock),
                new RecordCoverageCommandHandler(workItems, stageResults, criterionCoverage),
                new dev.asf.workmanagement.core.application.recorddeployment.RecordDeploymentCommandHandler(
                        productionRepository),
                new EnterStageCommandHandler(workItems),
                new EnterTasksCommandHandler(new TaskPlans(taskPlans)),
                new RecordTaskOutcomeCommandHandler(new TaskPlans(taskPlans)),
                new ReworkCommandHandler(workItems),
                new AwaitApprovalCommandHandler(workItems),
                new dev.asf.workmanagement.core.application.awaitaction.AwaitActionCommandHandler(workItems),
                new AwaitDeliveryCommandHandler(workItems),
                new RequestChangesCommandHandler(workItems),
                new CompleteWorkItemCommandHandler(workItems),
                new AwaitReviewCommandHandler(workItems),
                new ReviseWorkCommandHandler(workItems),
                new BlockInReviewCommandHandler(workItems),
                new MergeWorkItemCommandHandler(workItems),
                new CloseWorkItemCommandHandler(workItems),
                new BlockWorkItemCommandHandler(workItems),
                new RetryWorkItemCommandHandler(workItems),
                new AnswerWorkItemCommandHandler(workItems),
                new LookAtIssuesCommandHandler(
                        issueTracker, trackedIssues, trackerAccounts, intentIntake, workItemApi, clock),
                new TakeAnswersCommandHandler(issueTracker, trackedIssues, trackerAccounts, intentIntake, workItemApi),
                new ReportIssueCommandHandler(
                        issueTracker, trackedIssues, workItemApi, gateDecisions, changeDelivery, issueCommentText,
                        clock),
                new ForgetFirstLooksCommandHandler(trackedIssues),
                new SubmitIssueIntentCommandHandler(workItems, sandboxes, projectApi, clock),
                new AnswerAsRequesterCommandHandler(workItems, projectApi),
                new CancelWorkItemCommandHandler(workItems),
                new PauseWorkItemCommandHandler(workItems),
                new ResumeWorkItemCommandHandler(workItems),
                new CancelRunsCommandHandler(runs, toolCalls, cleaner, taskMerges, timeline, clock),
                new ObserveToolServerCommandHandler(externalTools, toolServers, clock),
                new ApproveExternalToolCommandHandler(externalTools, toolServers, toolApprovers, clock),
                new WithdrawExternalToolCommandHandler(externalTools, toolApprovers, operators, clock),
                new PublishAgentVersionsCommandHandler(
                        agentVersions, releases, pricedModels.names(), toolServers.toolNames(), artifactTypeApi,
                        clock),
                new PublishAgentVersionCommandHandler(versionDrafts, publishedVersions, clock),
                new ApproveAgentVersionCommandHandler(publishedVersions, clock),
                new DeclineAgentVersionCommandHandler(publishedVersions, clock),
                new ReleaseAgentVersionCommandHandler(releaseRule, releases, agentCanaries, clock),
                new StartCanaryCommandHandler(agentCanaries, releaseRule, sandboxes, canaryRules, clock),
                new WithdrawCanaryCommandHandler(agentCanaries, clock),
                new JudgeCanariesCommandHandler(agentCanaries, clock),
                new MarkRoundsUsedCommandHandler(agentPins, clock),
                new RequestRunCommandHandler(runs, agentPins, releases, agentCanaries, stageReports, taskMerges),
                new RequestMergeCommandHandler(taskMerges, clock),
                new MergeNextTaskCommandHandler(
                        taskMerges,
                        new TaskChanges(runs, taskMerges, stageReports, runArtifacts),
                        stageReports,
                        runArtifacts,
                        sandboxes,
                        cleaner,
                        clock,
                        mergeLease,
                        mergeRetryDelay,
                        mergeMaxAttempts),
                new ClaimRunCommandHandler(
                        runs, agentVersions, toolCalls, stageReports, artifactTypeApi, clock, lease,
                        maxAttempts, timeline, replays),
                new FailExhaustedRunsCommandHandler(runs, toolCalls, cleaner, timeline, clock, maxAttempts),
                new RemoveSandboxesCommandHandler(sandboxRemovals, cleaner),
                new RenewLeaseCommandHandler(runs, clock, lease),
                new OpenWorkspaceCommandHandler(runs),
                new ImportChangeCommandHandler(runArtifacts),
                new RequestTrialCommandHandler(publishedVersions, runs, runArtifacts),
                new RequestProposalCommandHandler(runs, releases),
                new RecordModelCallCommandHandler(runs, modelCalls),
                new RecordTranscriptReadCommandHandler(runs),
                new RecordWorkItemEndCommandHandler(transcripts, clock),
                new DeleteExpiredTranscriptsCommandHandler(transcripts, clock, retention.value()),
                new FinishRunCommandHandler(
                        runs, toolCalls, sandboxes, cleaner, agentVersions, runArtifacts, specifications,
                        taskMerges, workItemApi, iterationApi, timeline, clock, replays),
                new RequestReplayCommandHandler(
                        runs, runTraces, new Replayability(publishedVersions, stageReports, replays), replays),
                new StopReplayCommandHandler(runs, toolCalls, cleaner, timeline, clock),
                new AdmitToolCallCommandHandler(runs, toolCalls, clock),
                new FinishToolCallCommandHandler(runs, toolCalls),
                new RecordEgressCommandHandler(egressRequests),
                new RecordContextPackCommandHandler(runs, contextPacks),
                new SweepToolCallsCommandHandler(toolCalls),
                new CheckBudgetCommandHandler(budgets, costs, new ProjectBudgets(workItemApi, projectApi, defaultBudgets)),
                new SetBudgetCommandHandler(budgets, workItemApi),
                new RecordAuditEntryCommandHandler(auditEntries),
                new AssessRiskCommandHandler(
                        assessments, stageResults, policies, riskAssessor, workItemApi, projectApi, clock),
                new PublishPoliciesCommandHandler(policies, policyEngine, clock),
                new ActivatePolicyCommandHandler(policies, approvers, projectApi, clock),
                new RecordReviewedChangeCommandHandler(
                        reviewedChanges, reviewPins, workItemApi, reviewWorkflows, clock),
                new StopAutomaticMergingCommandHandler(mergeSwitches, approvers, clock),
                new ResumeAutomaticMergingCommandHandler(mergeSwitches, approvers, clock),
                new DrawMergeSampleCommandHandler(
                        mergeSamples, workItemApi, projectApi, new SecureRandom(), clock),
                new DecideMergeSampleCommandHandler(mergeSamples, approvers, clock),
                new dev.asf.governance.core.application.openactiongate.OpenActionGateCommandHandler(
                        gates, workItemApi, clock),
                new OpenGateCommandHandler(
                        gates, assessments, stageResults, workItemApi, verificationRecords, workflows, clock),
                new WithdrawGatesCommandHandler(gates),
                new RequestVerificationCommandHandler(verifications, clock),
                new ClaimVerificationCommandHandler(verifications, sandboxCleanup, verificationLease, clock),
                new RenewVerificationCommandHandler(verifications, verificationLease, clock),
                new EvaluateVerificationCommandHandler(
                        verifications, verifier, artifactStore, verificationRetryDelay, Duration.ofSeconds(2),
                        clock),
                new WithdrawVerificationsCommandHandler(verifications, sandboxCleanup),
                new RemoveCheckSandboxesCommandHandler(sandboxCleanup),
                new AcceptFindingCommandHandler(
                        acceptedFindings, verificationHistory, securityApprovers, workItemApi, clock),
                new RecordNoticeCommandHandler(notices, workItemApi, clock),
                new ClaimNoticeCommandHandler(notices, Duration.ofSeconds(60), clock),
                new RenewNoticeCommandHandler(notices, Duration.ofSeconds(60), clock),
                new AdvanceNoticeCommandHandler(noticeKeeper, notices, clock),
                new DecideCommandHandler(chatContacts, gateDecisions, notices, clock),
                new ApproveGateCommandHandler(gates, approvers, changeDelivery, clock),
                new RequestGateChangesCommandHandler(gates, approvers, changeDelivery, clock),
                new DeliverChangeCommandHandler(
                        changeSets, deliveryTargets, workItemApi, stageResults, gateRecords, verificationRecords, sourceHost,
                        workspace,
                        clock, new FactoryAddress(publicUrl, portal.served()),
                        new ReviewPosting(
                                reviews, deliveryTargets, workItemApi, stageResults, gateRecords, sourceHost),
                                automaticMerges)
                        .posting(diagnosisPosting(
                                diagnoses, deliveryTargets, workItemApi, stageResults, buildFailures, sourceHost,
                                watchedBranches)),
                new PublishSuiteVersionsCommandHandler(suiteVersions),
                new RequestEvaluationCommandHandler(evaluations, suites, agentReleases, sandboxes, clock),
                new StopEvaluationCommandHandler(evaluations, runApi, clock),
                new RecordTrialEndCommandHandler(evaluations),
                new StartTrialsCommandHandler(evaluations, suites, runApi, costs, trialStages, clock),
                new ClaimTrialGradingCommandHandler(evaluations, Duration.ofMinutes(1), clock),
                new RenewTrialGradingCommandHandler(evaluations, Duration.ofMinutes(1), clock),
                new GradeTrialCommandHandler(evaluations, suites, runApi, trialGrader),
                new EndEvaluationsCommandHandler(evaluations, costs, clock),
                new WithdrawChangeSetCommandHandler(changeSets, deliveryTargets, sourceHost, reviews)
                        .diagnoses(diagnoses),
                new PrepareReleaseCommandHandler(releaseRepository, deliveryTargets, projectApi, workflows, clock),
                new ReadReleaseCommandHandler(releaseRepository, changeSets, deliveryTargets, sourceHost,
                        new ReleaseBuilds(sourceHost, new BuildJudge(sourceHost, buildFailures, clock))),
                new RequestReleaseDraftCommandHandler(releaseRepository, releaseDrafts,
                        new ReleaseEvidence(stageResults, releaseTraces), stageResults, runApi, clock),
                new FinishReleaseDraftCommandHandler(releaseRepository, releaseDrafts, stageResults),
                new TakeReleaseDraftCommandHandler(releaseRepository, releaseDrafts),
                new StateStatementCommandHandler(releaseRepository,
                        new ReleaseReader(projectApi, workflows, new ReleaseEvidence(stageResults, releaseTraces), releaseDrafts),
                        clock),
                new WithdrawStatementCommandHandler(releaseRepository),
                new SubmitReleaseCommandHandler(releaseRepository, deliveryTargets, sourceHost,
                        new ReleaseBuilds(sourceHost, new BuildJudge(sourceHost, buildFailures, clock)),
                        new ReleaseEvidence(stageResults, releaseTraces), projectApi, workflows,
                        new AuditPackComposer(
                                provenanceRecords, verificationRecords, stageResults, releaseTraces, workItemApi),
                        auditPacks, clock),
                new TakeBackReleaseCommandHandler(releaseRepository, auditPacks, clock),
                new DecideReleaseCommandHandler(releaseRepository,
                        new ReleaseEvidence(stageResults, releaseTraces), projectApi, auditPacks, clock),
                new ChangeReleaseCommandHandler(releaseRepository),
                new CancelReleaseCommandHandler(
                        releaseRepository, auditPacks, new ReleaseTags(deliveryTargets, sourceHost), clock),
                new CheckDeploymentsCommandHandler(
                        releaseRepository, deploymentRepository, deliveryTargets, sourceHost),
                new ReportDeploymentCommandHandler(releaseRepository, deploymentRepository, deliveryTargets, clock),
                new dev.asf.changedelivery.core.application.reportproductiondeployment
                        .ReportProductionDeploymentCommandHandler(
                        releaseRepository, deploymentRepository, deliveryTargets, projectApi, clock),
                new dev.asf.operations.core.application.opencheck.OpenCheckCommandHandler(
                        deploymentChecks, telemetryTargets, clock),
                new dev.asf.operations.core.application.receivealert.ReceiveAlertCommandHandler(
                        incidents, operationsRepositories, clock),
                new dev.asf.operations.core.application.openregressionincident.OpenRegressionIncidentCommandHandler(incidents, deploymentChecks, clock),
                new dev.asf.operations.core.application.prepareincident.PrepareIncidentCommandHandler(
                        incidents, changeDelivery, incidentWork, workItemApi, runApi, maxOpenIncidents),
                new dev.asf.operations.core.application.publishincidentreport.PublishIncidentReportCommandHandler(
                        incidents, stageResults,
                        new dev.asf.operations.core.ActionProposals(runbooks, gateApi, workItemApi), gateApi,
                        workItemApi),
                new dev.asf.operations.core.application.startaction.StartActionCommandHandler(incidents, productionWorkflows, clock),
                new dev.asf.operations.core.application.checkrecovery.CheckRecoveryCommandHandler(incidents, telemetryTargets, telemetry, clock),
                new dev.asf.operations.core.application.closeincident.CloseIncidentCommandHandler(
                        incidents, new dev.asf.operations.core.OnCall(incidents, projectApi), workItemApi),
                new dev.asf.operations.core.application.starthotfix.StartHotfixCommandHandler(
                        incidents, new dev.asf.operations.core.OnCall(incidents, projectApi), incidentWork),
                new dev.asf.operations.core.application.proposerollback.ProposeRollbackCommandHandler(
                        incidents, new dev.asf.operations.core.ActionProposals(runbooks, gateApi, workItemApi),
                        workItemApi),
                new dev.asf.operations.core.application.publishrunbooks.PublishRunbooksCommandHandler(runbooks),
                new dev.asf.operations.core.application.approverunbook.ApproveRunbookCommandHandler(runbooks, projectApi, clock),
                new dev.asf.operations.core.application.evaluatecheck.EvaluateCheckCommandHandler(
                        deploymentChecks, telemetryTargets, telemetry, clock),
                new dev.asf.changedelivery.core.application.readdeployedwork.ReadDeployedWorkCommandHandler(
                        deploymentRepository, changeSets, deliveryTargets, sourceHost),
                new TagReleaseCommandHandler(releaseRepository, new ReleaseTags(deliveryTargets, sourceHost)),
                new OpenReviewCommandHandler(reviews, deliveryTargets, clock),
                new ImportPullRequestCommandHandler(
                        reviews, changeSets, deliveryTargets, workItemApi, runApi, sourceHost, workspace),
                new CheckPullRequestCommandHandler(
                        changeSets, deliveryTargets, workItemApi, runApi, sourceHost, workspace, clock,
                        feedbackMaxChars, new BuildJudge(sourceHost, buildFailures, clock), projectApi, automaticMerges),
                new ForgetBuildsCommandHandler(buildFailures, clock),
                new CheckBranchCommandHandler(
                        watchedBranches, deliveryTargets, sourceHost,
                        new BuildJudge(sourceHost, buildFailures, clock), clock),
                new OpenDiagnosisCommandHandler(diagnoses, deliveryTargets, clock),
                new PrepareDiagnosisCommandHandler(
                        diagnoses, changeSets, deliveryTargets, workItemApi, runApi, sourceHost, workspace,
                        new BuildJudge(sourceHost, buildFailures, clock),
                        diagnosisPosting(
                                diagnoses, deliveryTargets, workItemApi, stageResults, buildFailures, sourceHost,
                                watchedBranches)),
                new StartPreviewCommandHandler(
                        previews, workItemApi, previewRules, previewAddresses, versionChoice, clock, previewLifetime,
                        maxPreviews),
                new StopPreviewCommandHandler(previews),
                new OpenVisitCommandHandler(previews, visits, previewAddresses, clock),
                new EnterVisitCommandHandler(visits, clock),
                new RouteVisitCommandHandler(previews, visits, visitorSessions, projectApi, workItemApi),
                new ClaimPreviewCommandHandler(previews, clock, previewLease),
                new RenewPreviewCommandHandler(previews, clock, previewLease),
                new AdvancePreviewCommandHandler(previewAdvance)));
    }

    @Bean
    QueryBus queryBus(
            CampaignReader campaignReader,
            CampaignRepository campaignBriefs,
            @Lazy RepositoryFind repositoryFind,
            Contacts chatContacts,
            @Lazy GateDecisions gateDecisions,
            NoticeText noticeText,
            PreviewRules previewRules,
            @Lazy GateRecords gateRecords,
            PreviewRepository previews,
            PreviewAddressSettings previewAddresses,
            Workspace workspace,
            WorkItemRepository workItems,
            TrackedIssueRepository trackedIssues,
            WorkItemCounts workItemCounts,
            WorkItemList workItemList,
            OpenWorkList openWorkList,
            WorkFigures workFigures,
            dev.asf.workmanagement.core.domain.port.ProductionRepository productionRepository,
            EndedChanges endedChanges,
            ActiveIterations activeIterations,
            @Lazy WorkHistory workHistory,
            @Lazy Workflows workflows,
            @Lazy RiskTiers riskTiers,
            @Lazy ArtifactStore artifactStore,
            ArtifactRepository artifacts,
            ArtifactContent artifactContents,
            ArtifactTypeRepository artifactTypes,
            ExternalTools externalTools,
            ToolServers toolServers,
            ExternalToolOffers externalToolOffers,
            ToolApprovers toolApprovers,
            RunRepository runs,
            RunHistoryReader runHistory,
            RunTraceReader runTraces,
            RunListing runListing,
            Replays replays,
            ModelCallRepository modelCalls,
            TranscriptRepository transcripts,
            TranscriptRetention retention,
            AgentVersionRepository agentVersions,
            PublishedVersions publishedVersions,
            AgentPinRepository agentPins,
            ReleasedVersions releases,
            AgentCanaries agentCanaries,
            SandboxApi sandboxes,
            Clock clock,
            CoverageRules coverageRules,
            EndToEndRules endToEndRules,
            WorkflowCatalogue catalogue,
            WorkflowDefinitionRepository definitions,
            ProjectRepository projects,
            ProjectDraftRepository projectDrafts,
            WorkflowDraftRepository workflowDrafts,
            DraftChecks draftChecks,
            WorkflowText workflowText,
            AgentRoles workflowRoles,
            WorkflowVersionReader workflowVersionReader,
            @Lazy dev.asf.governance.api.ActivePolicy activePolicy,
            ProjectChecks projectChecks,
            ProjectReader projectReader,
            TemplateReader templateReader,
            People people,
            @Lazy Projects projectApi,
            BudgetRepository budgets,
            @Lazy RunCosts costs,
            @Lazy WorkItemApi workItemApi,
            BudgetAmounts defaultBudgets,
            RiskAssessmentRepository assessments,
            PolicyRepository policies,
            PolicyComparer policyComparer,
            GateRepository gates,
            Approvers approvers,
            dev.asf.operations.core.domain.port.RunbookRepository runbooks,
            dev.asf.operations.core.domain.port.IncidentRepository incidents,
            dev.asf.operations.core.domain.port.RepositoryNames operationsRepositories,
            dev.asf.operations.core.domain.port.DeploymentCheckRepository deploymentChecks,
            dev.asf.operations.core.domain.port.TelemetryTargets telemetryTargets,
            ChangeSetRepository changeSets,
            BuildFailureRepository buildFailures,
            DiagnosisRepository diagnoses,
            ReleaseRepository releaseRepository,
            DeploymentRepository deploymentRepository,
            AuditPackRepository auditPacks,
            ReleaseDraftRepository releaseDrafts,
            @Lazy ReleaseTraces releaseTraces,
            @Lazy ReleaseRecords releaseRecords,
            ReviewRepository reviews,
            SourceHost sourceHost,
            DeliveryTargets deliveryTargets,
            @Lazy ChangeDeliveryApi changeDelivery,
            @Lazy TaskApi taskApi,
            @Lazy RunHistory runHistoryApi,
            @Lazy StageResults stageResults,
            AuditEntryRepository auditEntries,
            @Lazy VerificationHistory verificationHistory,
            ContextPackRepository contextPacks,
            EvaluationRepository evaluations,
            SuiteCatalogue suites,
            Operators operators,
            PricedModels pricedModels,
            @Lazy WorkOutcomes workOutcomes,
            @Lazy AgentReleases agentReleases,
            VersionDrafts versionDrafts,
            @Lazy AgentEvaluations agentEvaluations,
            TaskMergeRepository taskMerges,
            TaskPlanRepository taskPlans,
            PlannedProjects plannedProjects,
            Backlogs backlogs,
            RequirementReader requirementReader,
            IterationRepository iterations,
            RequirementRepository requirementRepository,
            IterationPlans iterationPlans,
            IterationReader iterationReader,
            ScopeChanges scopeChanges,
            @Lazy EvaluationReports evaluationReports,
            AutomaticMergeSwitchRepository mergeSwitches,
            MergeSampleRepository mergeSamples,
            GateRepository mergeGates,
            PolicyEngine mergePolicyEngine,
            @Lazy VerificationRecords mergeVerifications,
            @Lazy WorkItemApi mergeWorkItems,
            @Lazy Workflows mergeWorkflows,
            Approvers mergeApprovers,
            @Value("${asf.automatic-merge.max-waiting-reviews:10}") int maxWaitingReviews,
            ReviewedChanges reviewedChanges,
            @Lazy dev.asf.governance.api.MergeSamples overviewSamples,
            @Lazy dev.asf.governance.api.AutomaticMerges overviewMerges) {
        var stageReports = new StageReports(artifactStore);
        var provenance = new ProvenanceComposer(
                workItemApi, taskApi, runHistoryApi, changeDelivery, releaseRecords, assessments, gates,
                auditEntries, mergeSamples);
        var projectAccess = new ProjectAccessPolicy(projects, people);
        var gateReader = new GateReader(approvers, workItemApi, changeDelivery, assessments);
        return new SynchronousQueryBus(List.of(
                new FindWorkItemQueryHandler(workItems),
                new FindIssueWorkQueryHandler(workItems),
                new FindUnfinishedIssuesQueryHandler(trackedIssues),
                new FindWorkItemBriefQueryHandler(workItems, campaignBriefs),
                new FindCampaignQueryHandler(campaignBriefs, campaignReader),
                new FindCampaignsQueryHandler(campaignBriefs, campaignReader),
                new FindTasksQueryHandler(workItems, taskPlans),
                new FindIterationsQueryHandler(plannedProjects, iterationReader),
                new FindIterationQueryHandler(plannedProjects, backlogs, iterationPlans, iterationReader),
                new FindProposalCandidatesQueryHandler(iterations),
                new FindScopeImpactQueryHandler(plannedProjects, backlogs, iterationPlans, scopeChanges),
                new FindScopeApprovalsQueryHandler(iterationReader, backlogs),
                new FindRunningIterationQueryHandler(iterations),
                new FindRequirementsQueryHandler(plannedProjects, backlogs),
                new FindRequirementQueryHandler(plannedProjects, backlogs, requirementReader),
                new FindTaskPassQueryHandler(taskPlans),
                new FindWorkItemProgressQueryHandler(workItems, workflows),
                new FindWorkItemsQueryHandler(workItemList, riskTiers, costs, projectApi),
                new FindSimilarWorkQueryHandler(openWorkList, sandboxes, projectApi, workflows),
                new CountWorkItemsQueryHandler(workItemCounts),
                new FindOverviewQueryHandler(
                        workFigures, workflows, projectApi, workHistory, activeIterations, campaignBriefs,
                        campaignReader, overviewSamples, overviewMerges),
                new FindDeliveryFiguresQueryHandler(
                        endedChanges, productionRepository),
                new FindFigureWorkQueryHandler(
                        endedChanges, productionRepository),
                new FindWorkOutcomesQueryHandler(endedChanges, workHistory),
                new FindReleaseTracesQueryHandler(workItems, requirementRepository, iterations),
                new FindArtifactQueryHandler(artifacts, artifactContents),
                new FindLatestArtifactQueryHandler(artifacts, artifactContents),
                new FindStageArtifactsQueryHandler(artifacts, artifactContents),
                new FindWorkItemArtifactsQueryHandler(artifacts, artifactContents),
                new FindRunArtifactsQueryHandler(artifacts),
                new FindWorkItemRecordsQueryHandler(artifacts),
                new FindArtifactVersionsQueryHandler(artifacts),
                new FindArtifactTypeQueryHandler(artifactTypes),
                new FindRepositoriesQueryHandler(sandboxes, projectApi),
                new FindTokenGrantQueryHandler(runs, agentVersions, stageReports, externalToolOffers, clock),
                new FindExternalToolsQueryHandler(externalTools, externalToolOffers),
                new FindToolDefinitionQueryHandler(externalTools),
                new FindStartingChangeQueryHandler(runs, stageReports, clock),
                new FindStartingMergeQueryHandler(
                        runs,
                        new TaskChanges(runs, taskMerges, stageReports, new RunArtifacts(artifactStore)),
                        clock),
                new FindPlanQueryHandler(stageReports),
                new FindScopeProposalQueryHandler(stageReports),
                new FindRunModelQueryHandler(runs, agentVersions),
                new FindChangesQueryHandler(stageReports),
                new FindStageResultsQueryHandler(runs, stageReports),
                new FindReleaseNotesQueryHandler(stageReports),
                new FindSpecificationsQueryHandler(new Specifications(artifactStore, agentVersions, workItemApi)),
                new FindDiagnosisQueryHandler(new Diagnoses(artifactStore)),
                new dev.asf.agentexecution.core.application.findincidentreport.FindIncidentReportQueryHandler(
                        new dev.asf.agentexecution.core.IncidentReports(artifactStore)),
                new FindImportedChangesQueryHandler(stageReports),
                new FindAgentReportsQueryHandler(stageReports, workItemApi),
                new FindPreviousChangesQueryHandler(stageReports),
                new FindRunHistoryQueryHandler(runHistory, artifactStore),
                new FindByCommitQueryHandler(changeSets),
                new FindProvenanceQueryHandler(provenance),
                new FindProvenanceByCommitQueryHandler(changeDelivery, provenance),
                new FindAuditEntriesQueryHandler(auditEntries),
                new FindUsageQueryHandler(modelCalls, agentPins),
                new FindContextPacksQueryHandler(contextPacks),
                new FindTranscriptQueryHandler(runs, transcripts, clock, retention.value()),
                new FindRunsQueryHandler(runListing),
                new FindRunTraceQueryHandler(
                        runs, runTraces, artifactStore, transcripts, clock, retention.value(),
                        new Replayability(publishedVersions, stageReports, replays), replays),
                new FindTranscriptAttemptQueryHandler(transcripts, clock, retention.value()),
                new FindRunStepQueryHandler(runs, runTraces, transcripts, artifactStore, clock, retention.value()),
                new FindRunCostQueryHandler(runs, modelCalls),
                new FindAgentsQueryHandler(publishedVersions, releases, agentCanaries, agentEvaluations),
                new FindAgentVersionQueryHandler(publishedVersions),
                new FindVersionRefusalQueryHandler(publishedVersions),
                new FindVersionsInUseQueryHandler(
                        publishedVersions, releases, agentCanaries, new VersionScores(agentEvaluations), clock),
                new FindAgentRoleQueryHandler(
                        publishedVersions, releases, agentCanaries, agentEvaluations, operators, pricedModels.names(),
                        externalToolOffers, reviewedChanges),
                new FindCanaryComparisonQueryHandler(agentCanaries, releases, workOutcomes, clock),
                new FindAgentDecisionsQueryHandler(
                        agentCanaries, publishedVersions, releases, externalTools, toolServers, clock),
                new CheckAgentVersionQueryHandler(versionDrafts),
                new FindAgentCanariesQueryHandler(agentCanaries),
                new FindEvaluationsQueryHandler(evaluations, evaluationReports),
                new FindEvaluationQueryHandler(evaluations, evaluationReports),
                new FindStandingQueryHandler(evaluations, suites),
                new FindScoreQueryHandler(evaluations, suites),
                new FindEvaluationRefusalQueryHandler(new EvaluationRule(agentReleases, suites)),
                new FindAgentReleasesQueryHandler(releases),
                new FindWorkItemCostQueryHandler(modelCalls),
                new FindWorkItemCostsQueryHandler(modelCalls),
                new FindCoverageSupportQueryHandler(coverageRules),
                new FindEndToEndSupportQueryHandler(endToEndRules),
                new SearchRepositoryQueryHandler(repositoryFind),
                new FindCurrentWorkflowQueryHandler(catalogue, definitions),
                new FindWorkflowDraftQueryHandler(
                        workflowDrafts, definitions, workflowText, workflowRoles, activePolicy, people, projects),
                new FindWorkflowDraftsQueryHandler(workflowDrafts),
                new FindRecentWorkQueryHandler(workHistory, workFigures),
                new FindRecordedRisksQueryHandler(assessments),
                new FindRoleCostsQueryHandler(modelCalls),
                new FindWorkflowVersionQueryHandler(workflowVersionReader),
                new FindWorkflowVersionsQueryHandler(workflowVersionReader),
                new CheckWorkflowDraftQueryHandler(workflowDrafts, draftChecks),
                new WalkWorkflowQueryHandler(),
                new FindWorkflowQueryHandler(definitions),
                new FindAutomaticMergeFitQueryHandler(definitions, workflowRoles),
                new ChooseActionQueryHandler(),
                new ComposeInstructionsQueryHandler(),
                new FindBudgetQueryHandler(
                        budgets, costs, workItemApi, new ProjectBudgets(workItemApi, projectApi, defaultBudgets)),
                new FindRunBudgetQueryHandler(
                        budgets, costs, new ProjectBudgets(workItemApi, projectApi, defaultBudgets)),
                new FindRiskQueryHandler(assessments),
                new FindPoliciesQueryHandler(policies),
                new FindPolicyQueryHandler(policies),
                new FindPolicyActivationsQueryHandler(policies),
                new FindPolicyComparisonQueryHandler(policies, assessments, policyComparer, projectApi, approvers),
                new FindTiersQueryHandler(assessments),
                new OpenDecisionQueryHandler(chatContacts, gateDecisions, workItemApi, noticeText),
                new FindGateQueryHandler(gates, gateReader),
                new FindGateRecordQueryHandler(assessments, gates),
                new FindOpenGateQueryHandler(gates),
                new FindReturnedWorkQueryHandler(gates),
                new FindEndedWorkQueryHandler(auditEntries),
                new FindLastBlockedQueryHandler(auditEntries),
                new FindWorkEndsQueryHandler(auditEntries),
                new FindReworkRoundsQueryHandler(auditEntries),
                new FindWorkItemSpecificationsQueryHandler(stageResults, gates, workItemApi),
                new FindWorkItemGatesQueryHandler(gates, workItemApi, gateReader),
                new FindDecidableGatesQueryHandler(gates, gateReader, projectApi),
                new FindWorkItemOfGateQueryHandler(gates),
                new FindGateOutlineQueryHandler(gates),
                new FindGateDecidersQueryHandler(gates, gateReader, projectApi),
                new CheckGateAccessQueryHandler(gates, workItemApi, projectApi),
                new FindProjectOfRepositoryQueryHandler(projects, catalogue, definitions),
                new FindProjectOutlineQueryHandler(projects, catalogue, definitions),
                new FindProjectAccessQueryHandler(projectAccess),
                new FindMaySubmitQueryHandler(projectAccess),
                new FindApproverRolesQueryHandler(projectAccess),
                new FindRiskClassesInUseQueryHandler(projects),
                new CheckProjectQueryHandler(projects, projectChecks),
                new FindProjectQueryHandler(projects, projectAccess, projectReader),
                new FindProjectsQueryHandler(
                        projects, projectDrafts, projectAccess, projectReader, people, sandboxes),
                new FindPeopleQueryHandler(people),
                new FindProjectDraftQueryHandler(projectDrafts),
                new FindWorkflowTemplatesQueryHandler(templateReader),
                new FindActivePolicyQueryHandler(policies),
                new FindAutomaticMergingQueryHandler(mergeSwitches, mergeApprovers, projectApi),
                new FindMergeSampleQueryHandler(mergeSamples, mergeApprovers),
                new FindMergeSamplesQueryHandler(mergeSamples, mergeApprovers, projectApi),
                new FindMergeReviewsQueryHandler(mergeSamples),
                new DecideAutomaticMergeQueryHandler(
                        mergeSwitches, assessments, policies, new RiskAssessor(mergePolicyEngine), mergeGates,
                        mergeSamples, mergeWorkItems, projectApi, mergeWorkflows, mergeVerifications,
                        positive(maxWaitingReviews)),
                new FindVerificationsQueryHandler(verificationHistory, workItemApi),
                new FindLatestVerificationsQueryHandler(verificationHistory),
                new FindDeliversQueryHandler(deliveryTargets),
                new FindNamesChecksQueryHandler(deliveryTargets),
                new FindReviewabilityQueryHandler(deliveryTargets, changeSets, reviews, sourceHost),
                new FindReleasesQueryHandler(releaseRepository, new ReleaseReader(projectApi, workflows,
                        new ReleaseEvidence(stageResults, releaseTraces), releaseDrafts), projectApi, workflows),
                new FindDeploymentsQueryHandler(releaseRepository, deploymentRepository, deliveryTargets),
                new dev.asf.changedelivery.core.application.findrecentdeployments.FindRecentDeploymentsQueryHandler(
                        deploymentRepository, changeSets, deliveryTargets, sourceHost),
                new dev.asf.operations.core.application.findincidents.FindIncidentsQueryHandler(
                        incidents, operationsRepositories, projectApi, workItemApi),
                new dev.asf.operations.core.application.findincident.FindIncidentQueryHandler(incidents, projectApi, workItemApi),
                new dev.asf.operations.core.application.findincidentbrief.FindIncidentBriefQueryHandler(incidents, workItemApi),
                new dev.asf.operations.core.application.findrunbooks.FindRunbooksQueryHandler(runbooks, projectApi),
                new dev.asf.operations.core.application.findactionoutcome.FindActionOutcomeQueryHandler(incidents, projectApi),
                new dev.asf.operations.core.application.findpendingchecks.FindPendingChecksQueryHandler(deploymentChecks),
                new dev.asf.operations.core.application.findregression.FindRegressionQueryHandler(
                        deploymentChecks, projectApi),
                new dev.asf.operations.core.application.findchecks.FindChecksQueryHandler(deploymentChecks, telemetryTargets, projectApi),
                new FindReleaseApprovalsQueryHandler(releaseRepository, projectApi),
                new FindAuditPackQueryHandler(releaseRepository, auditPacks, projectApi),
                new FindAuditPackFileQueryHandler(auditPacks),
                new FindReleaseSignOffQueryHandler(releaseRepository, projectApi),
                new FindReleaseRecordQueryHandler(
                        releaseRepository, projectApi, workflows, deploymentRepository),
                new FindReleaseQueryHandler(releaseRepository, new ReleaseReader(projectApi, workflows,
                        new ReleaseEvidence(stageResults, releaseTraces), releaseDrafts)),
                new FindProjectRepositoriesQueryHandler(projects),
                new FindReviewQueryHandler(reviews),
                new FindPullRequestQueryHandler(changeSets, deliveryTargets, buildFailures),
                new FindBuildFailuresQueryHandler(deliveryTargets, projectApi, buildFailures, diagnoses),
                new FindDiagnosabilityQueryHandler(deliveryTargets, changeSets, diagnoses, sourceHost),
                new FindDiagnosisBuildQueryHandler(diagnoses, buildFailures, stageResults),
                new FindRepeatingDiagnosesQueryHandler(diagnoses),
                new FindPullRequestEndsQueryHandler(changeSets),
                new FindAuthorsQueryHandler(changeSets),
                new FindBranchHeadQueryHandler(changeSets),
                new FindBranchChangeQueryHandler(changeSets, deliveryTargets, sourceHost, workspace),
                new FindFollowedQueryHandler(changeSets),
                new FindPreviewQueryHandler(previews, previewAddresses, previewRules, workItemApi, gateRecords)));
    }

    private static DiagnosisPosting diagnosisPosting(
            DiagnosisRepository diagnoses,
            DeliveryTargets targets,
            WorkItemApi workItems,
            StageResults stageResults,
            BuildFailureRepository failures,
            SourceHost host,
            WatchedBranchRepository branches) {
        return new DiagnosisPosting(
                diagnoses, targets, workItems, stageResults, failures, host,
                diagnosis -> diagnosis.branch() == null
                        ? Optional.empty()
                        : branches.find(diagnosis.repository())
                                .filter(watched -> watched.brokenSince() == null && watched.lastPassed() != null
                                        && !watched.lastPassed().equals(diagnosis.commit()))
                                .map(_ -> "A later commit of the branch has passed since."));
    }
    /** Without it, no change could ever merge without a person, or nobody need ever review one. */
    static int positive(int maxWaitingReviews) {
        if (maxWaitingReviews < 1) {
            throw new IllegalStateException(
                    "asf.automatic-merge.max-waiting-reviews must be at least 1, not " + maxWaitingReviews);
        }
        return maxWaitingReviews;
    }

}
