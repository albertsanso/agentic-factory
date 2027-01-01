package dev.asf.controlplane;

import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.governance.api.AutomaticMergingResumed;
import dev.asf.governance.api.AutomaticMergingStopped;
import dev.asf.governance.api.MergeDrawn;
import dev.asf.governance.api.MergeReviewed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.changedelivery.api.DeliveryFailed;
import dev.asf.changedelivery.api.PullRequestFeedback;
import dev.asf.changedelivery.api.FeedbackKind;
import dev.asf.governance.core.JournalTypes;
import dev.asf.governance.api.GateDecided;
import dev.asf.governance.api.PolicyActivated;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemBlocked;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

/** Each event is mapped to an entry or excluded, and an entry never holds content. */
class AuditEventsTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 1));
    private static final RunId RUN = new RunId(new UUID(0, 2));

    @Test
    void everyEventIsMappedOrExcluded() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(
                    org.springframework.beans.factory.annotation.AnnotatedBeanDefinition definition) {
                return true;
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(DomainEvent.class));

        var events = scanner.findCandidateComponents("dev.asf").stream()
                .map(definition -> definition.getBeanClassName())
                .filter(name -> !name.contains("Test") && !name.contains("$"))
                .map(name -> {
                    try {
                        return Class.forName(name);
                    } catch (ClassNotFoundException e) {
                        throw new IllegalStateException(e);
                    }
                })
                .filter(type -> !type.isInterface())
                .toList();

        assertThat(events).hasSizeGreaterThan(15);
        for (var type : events) {
            assertThat(AuditEvents.decided(type))
                    .as("%s is neither mapped nor excluded", type.getName())
                    .isTrue();
            assertThat(AuditEvents.types().known())
                    .as("the relay does not deliver %s", type.getName())
                    .contains(type.getSimpleName());
        }
    }

    @Test
    void anExternalToolIsRecordedByNameAndDigestsAndNothingThatAnybodyWrote() {
        var events = List.<DomainEvent>of(
                new dev.asf.agentexecution.api.ExternalToolWithheld("docs__search", "old", "new"),
                new dev.asf.agentexecution.api.ExternalToolApproved("docs__search", "new", "ada"),
                new dev.asf.agentexecution.api.ExternalToolWithdrawn("docs__search", "new", "ada"));

        for (var event : events) {
            assertThat(AuditEvents.of(event).orElseThrow().detail().keySet())
                    .isSubsetOf("tool", "digest", "approvedDigest", "seenDigest");
        }
    }

    /** Figures about work read the journal by these names. */
    @Test
    void whatEndsAndBlocksWorkIsRecordedUnderTheNamesThatFiguresRead() {
        assertThat(typeOf(new dev.asf.workmanagement.api.WorkItemDone(WORK_ITEM, "repo", null, null))).isEqualTo(JournalTypes.DONE);
        assertThat(typeOf(new dev.asf.workmanagement.api.WorkItemCancelled(WORK_ITEM, "repo", null, null)))
                .isEqualTo(JournalTypes.CANCELLED);
        assertThat(typeOf(new WorkItemBlocked(WORK_ITEM, "repo", "stage", List.of("coder")))).isEqualTo(JournalTypes.BLOCKED);
        assertThat(typeOf(new dev.asf.workmanagement.api.ReworkRoundStarted(WORK_ITEM, "repo", null, "checks")))
                .isEqualTo(JournalTypes.REWORK_ROUND);
    }

    private static String typeOf(DomainEvent event) {
        var mapped = AuditEvents.of(event).orElseThrow();
        assertThat(mapped.workItemId()).isEqualTo(WORK_ITEM);
        return mapped.type();
    }

    @Test
    void aReleaseIsRecordedWithItsVersionAndDigestAndWhoActed() {
        var signed = AuditEvents.of(new dev.asf.changedelivery.api.ReleaseDecided(
                        "shop", 2, "1.2.0", "digest", "cal", "qa-lead", true, true))
                .orElseThrow();
        assertThat(signed.actor()).isEqualTo("cal");
        assertThat(signed.detail())
                .containsEntry("project", "shop")
                .containsEntry("version", "1.2.0")
                .containsEntry("role", "qa-lead")
                .containsEntry("digest", "digest");

        var stated = AuditEvents.of(new dev.asf.changedelivery.api.ReleaseStatementMade(
                        "shop", 2, "1.2.0", "eve", List.of("outside:api:#7")))
                .orElseThrow();
        assertThat(stated.actor()).isEqualTo("eve");
        // Which change, and no word of the explanation: the event has none to give.
        assertThat(stated.detail()).containsEntry("covers", "outside:api:#7");
        assertThat(stated.detail().keySet()).containsOnly("project", "release", "version", "covers");
        var tagged = AuditEvents.of(new dev.asf.changedelivery.api.ReleaseTagged("shop", 1, "1.0", "digest", "api"))
                .orElseThrow();
        assertThat(tagged.detail().keySet()).containsOnly("project", "release", "version", "digest", "repository");
        var reported = AuditEvents.of(new dev.asf.changedelivery.api.DeploymentRecorded(
                        "shop", 1, "1.0", "digest", "api", "production", "pipeline"))
                .orElseThrow();
        assertThat(reported.detail()).containsEntry("environment", "production").containsEntry("source", "reported");
        var found = AuditEvents.of(new dev.asf.changedelivery.api.DeploymentRecorded(
                        "shop", 1, "1.0", null, "api", "production", null))
                .orElseThrow();
        assertThat(found.detail()).containsEntry("source", "platform");
    }

    @Test
    void anEventThatIsNeitherMappedNorExcludedIsRefused() {
        record Unknown() implements DomainEvent {}

        assertThat(AuditEvents.decided(Unknown.class)).isFalse();
        assertThatThrownBy(() -> AuditEvents.of(new Unknown())).hasMessageContaining("neither mapped nor excluded");
    }

    @Test
    void anEntryHoldsNoFindingsCommentsFeedbackOrReasons() {
        var events = List.<DomainEvent>of(
                new DefectsFound(RUN, WORK_ITEM, "test", "SECRET findings", "tester", 1),
                new RunFailed(RUN, WORK_ITEM, "implement", "SECRET reason", "coder", 1),
                new dev.asf.workmanagement.api.TasksBlocked(WORK_ITEM, "implement", RUN, "SECRET reason"),
                new dev.asf.agentexecution.api.TaskMergeFailed(
                        UUID.randomUUID(), WORK_ITEM, "implement", "T1", RUN, "SECRET reason"),
                new dev.asf.agentexecution.api.TaskMergeConflict(
                        UUID.randomUUID(), WORK_ITEM, "implement", "T1", RUN, List.of("SECRET.txt")),
                new DeliveryFailed(WORK_ITEM, RUN, "SECRET reason"),
                new WorkItemBlocked(WORK_ITEM, "repo", "SECRET reason", List.of("SECRET role")),
                new PullRequestFeedback(
                        WORK_ITEM, RUN, UUID.randomUUID(), List.of(FeedbackKind.REVIEW), "SECRET feedback", true),
                new GateDecided(
                        UUID.randomUUID(), WORK_ITEM, "test", RUN, true, "bob", "SECRET comment", Instant.EPOCH));

        for (var event : events) {
            var mapped = AuditEvents.of(event).orElseThrow();
            assertThat(mapped.detail().toString()).as(mapped.type()).doesNotContain("SECRET");
            assertThat(String.valueOf(mapped.actor())).as(mapped.type()).doesNotContain("SECRET");
        }
    }

    @Test
    void aReplayIsRecordedWithThePersonAndTheRunThatItRepeatsAndNoContent() {
        var repeated = new dev.asf.platform.kernel.RunId(UUID.randomUUID());
        for (var event : List.<DomainEvent>of(
                new dev.asf.agentexecution.api.ReplayRequested(RUN, repeated, "ops"),
                new dev.asf.agentexecution.api.ReplayStopped(RUN, repeated, "ops"))) {
            var mapped = AuditEvents.of(event).orElseThrow();
            assertThat(mapped.actor()).isEqualTo("ops");
            assertThat(mapped.runId()).isEqualTo(RUN);
            assertThat(mapped.detail()).isEqualTo(java.util.Map.of("replayOf", repeated.value()));
        }
        var ended = AuditEvents.of(new dev.asf.agentexecution.api.ReplayEnded(RUN, repeated, "FAILED", 2))
                .orElseThrow();
        assertThat(ended.actor()).isNull();
        assertThat(ended.detail())
                .containsOnlyKeys("replayOf", "outcome", "attempts");
    }

    @Test
    void aPublishedAgentVersionIsRecordedWithTheNamesOfWhatChangedAndThePerson() {
        var published = AuditEvents.of(new dev.asf.agentexecution.api.AgentVersionPublished(
                        "coder", "1.2.1000", "1.2.0", List.of("prompt", "tools"), true, "ann"))
                .orElseThrow();
        assertThat(published.type()).isEqualTo("AgentVersionPublished");
        assertThat(published.actor()).isEqualTo("ann");
        assertThat(published.detail()).isEqualTo(java.util.Map.of(
                "role", "coder", "version", "1.2.1000", "base", "1.2.0", "changedSettings", "prompt, tools",
                "waiting", true));

        for (var decision : List.<DomainEvent>of(
                new dev.asf.agentexecution.api.AgentVersionApproved("coder", "1.2.1000", "bob"),
                new dev.asf.agentexecution.api.AgentVersionDeclined("coder", "1.2.1000", "bob"))) {
            var mapped = AuditEvents.of(decision).orElseThrow();
            assertThat(mapped.actor()).isEqualTo("bob");
            assertThat(mapped.detail()).isEqualTo(java.util.Map.of("role", "coder", "version", "1.2.1000"));
        }
    }

    @Test
    void aWorkflowVersionIsRecordedWithEachChangedSettingAndNoReasonTitleOrUse() {
        var published = AuditEvents.of(new dev.asf.projectworkflow.api.WorkflowVersionPublished(
                        "simple@2.0.1000", "simple@2.0.0",
                        List.of(
                                new dev.asf.projectworkflow.api.ProjectSettingChange(
                                        "stage review.gate.approvers.security", null, "from tier 1"),
                                new dev.asf.projectworkflow.api.ProjectSettingChange(
                                        "stage test.exit.min-coverage", "80", null)),
                        true, List.of("payments", "shop"), "ann"))
                .orElseThrow();
        assertThat(published.actor()).isEqualTo("ann");
        assertThat(published.detail()).isEqualTo(java.util.Map.of(
                "version", "simple@2.0.1000", "base", "simple@2.0.0", "lessControl", true,
                "projects", "payments, shop",
                "stage review.gate.approvers.security.to", "from tier 1",
                "stage test.exit.min-coverage.from", "80"));
        var retired = AuditEvents.of(new dev.asf.projectworkflow.api.WorkflowVersionRetired("simple@2.0.1000", "bob"))
                .orElseThrow();
        assertThat(retired.detail()).isEqualTo(java.util.Map.of("version", "simple@2.0.1000"));
        assertThat(java.util.Arrays.stream(dev.asf.projectworkflow.api.WorkflowVersionPublished.class
                        .getRecordComponents()).map(java.lang.reflect.RecordComponent::getName))
                .doesNotContain("reason", "title", "use");
    }

    /** The events have no field that could hold them, so that no payload or entry does. */
    @Test
    void noEventAboutAnAgentVersionHasAPromptOrAReason() {
        for (var type : List.of(
                dev.asf.agentexecution.api.AgentVersionPublished.class,
                dev.asf.agentexecution.api.AgentVersionApproved.class,
                dev.asf.agentexecution.api.AgentVersionDeclined.class)) {
            assertThat(type.getRecordComponents())
                    .extracting(java.lang.reflect.RecordComponent::getName)
                    .doesNotContain("prompt", "reason", "publishReason", "declineReason");
        }
    }

    @Test
    void aPlanIsRecordedWithTheNumberOfItsTasksAndARunWithItsTask() {
        var plan = AuditEvents.of(new dev.asf.workmanagement.api.PlanCreated(WORK_ITEM, RUN, 3)).orElseThrow();
        assertThat(plan.runId()).isEqualTo(RUN);
        assertThat(plan.detail()).isEqualTo(java.util.Map.of("tasks", 3));

        var run = AuditEvents.of(new dev.asf.agentexecution.api.RunStarted(
                        RUN, WORK_ITEM, "implement", 1, "coder", "1.2.0", "T1"))
                .orElseThrow();
        assertThat(run.detail()).containsEntry("task", "T1");

        // The work item waits for a pass through the stage, which is not shown as a run.
        var finished = AuditEvents.of(new dev.asf.workmanagement.api.TasksFinished(WORK_ITEM, "implement", RUN))
                .orElseThrow();
        assertThat(finished.runId()).isNull();
        assertThat(finished.detail()).containsEntry("pass", RUN.value());
    }

    @Test
    void aGateDecisionNamesTheApprover() {
        var mapped = AuditEvents.of(new GateDecided(
                        UUID.randomUUID(), WORK_ITEM, "test", RUN, false, "bob", "no", Instant.EPOCH))
                .orElseThrow();

        assertThat(mapped.actor()).isEqualTo("bob");
        assertThat(mapped.detail()).containsEntry("approved", false);
    }

    @Test
    void anApprovalSaysWhetherItWasSigned() {
        for (var signed : new boolean[] {true, false}) {
            var mapped = AuditEvents.of(new GateDecided(
                            UUID.randomUUID(), WORK_ITEM, "test", RUN, true, "bob", null, Instant.EPOCH, signed))
                    .orElseThrow();

            assertThat(mapped.detail()).containsEntry("signed", signed);
        }
    }

    @Test
    void aMergeByTheFactoryNamesNoPersonAndWhatItRestedOnAndOneByAPersonNamesThem() {
        var grounds = new PullRequestMerged.Grounds("head", 0, "1.1.0", java.util.List.of("build", "test"));
        var factory = AuditEvents.of(new PullRequestMerged(WORK_ITEM, "abc", "asf[bot]", true, grounds))
                .orElseThrow();
        var person = AuditEvents.of(new PullRequestMerged(WORK_ITEM, "abc", "alice")).orElseThrow();

        assertThat(factory.actor()).isNull();
        assertThat(factory.detail()).isEqualTo(java.util.Map.of(
                "mergeCommit", "abc", "automatic", true, "head", "head", "tier", 0, "policyVersion", "1.1.0",
                "checks", "build, test"));
        assertThat(person.actor()).isEqualTo("alice");
        assertThat(person.detail()).isEqualTo(java.util.Map.of("mergeCommit", "abc"));
    }

    @Test
    void theSwitchAndTheReviewsNameWhoActedAndNoReasonOrDescription() {
        var stopped = AuditEvents.of(new AutomaticMergingStopped("guard")).orElseThrow();
        var resumed = AuditEvents.of(new AutomaticMergingResumed("olga")).orElseThrow();
        var reviewed = AuditEvents.of(new MergeReviewed(WORK_ITEM, true, "bob")).orElseThrow();

        assertThat(stopped.actor()).isEqualTo("guard");
        assertThat(resumed.actor()).isEqualTo("olga");
        assertThat(resumed.detail()).isEmpty();
        assertThat(reviewed.actor()).isEqualTo("bob");
        assertThat(reviewed.detail()).isEqualTo(java.util.Map.of("result", "DEFECT"));
        assertThat(AuditEvents.of(new MergeDrawn(WORK_ITEM, true)).orElseThrow().detail())
                .isEqualTo(java.util.Map.of("drawn", true));
    }

    @Test
    void anActivationOfAPolicyNamesBothVersionsAndThePersonAndTheFirstOneNoPerson() {
        var changed = AuditEvents.of(new PolicyActivated("1.1.0", "1.0.0", "guard")).orElseThrow();
        assertThat(changed.type()).isEqualTo("PolicyActivated");
        assertThat(changed.actor()).isEqualTo("guard");
        assertThat(changed.detail()).isEqualTo(java.util.Map.of("version", "1.1.0", "previous", "1.0.0"));

        var first = AuditEvents.of(new PolicyActivated("1.0.0", null, "system")).orElseThrow();
        assertThat(first.actor()).isNull();
        assertThat(first.source()).isNull();
        assertThat(first.detail()).isEqualTo(java.util.Map.of("version", "1.0.0"));
    }

    @Test
    void theRequestAndThePostingOfAReviewNameThePersonAndTheCommit() {
        var requested = AuditEvents.of(new dev.asf.workmanagement.api.ReviewRequested(WORK_ITEM, "ann", "demo", 7))
                .orElseThrow();
        var posted = AuditEvents.of(
                        new dev.asf.changedelivery.api.ReviewPosted(WORK_ITEM, RUN, 7, "url", "abc123"))
                .orElseThrow();

        assertThat(requested.actor()).isEqualTo("ann");
        assertThat(requested.detail()).containsEntry("repository", "demo").containsEntry("pullRequest", 7);
        assertThat(posted.detail()).containsEntry("commit", "abc123").containsOnlyKeys("number", "url", "commit");
    }

    @Test
    void aDiagnosisNamesWhoAskedForItAndNobodyForAWatchedBranch() {
        var requested = AuditEvents.of(new dev.asf.workmanagement.api.DiagnosisRequested(
                        WORK_ITEM, "ann", "demo", 7, "c1"))
                .orElseThrow();
        var automatic = AuditEvents.of(new dev.asf.workmanagement.api.DiagnosisRequested(
                        WORK_ITEM, "factory", "demo", null, "c2"))
                .orElseThrow();
        var posted = AuditEvents.of(new dev.asf.changedelivery.api.DiagnosisPosted(
                        WORK_ITEM, RUN, "demo", "c1", "url", 7, false, "someone"))
                .orElseThrow();

        assertThat(requested.actor()).isEqualTo("ann");
        assertThat(requested.detail()).containsEntry("pullRequest", 7).containsEntry("commit", "c1");
        assertThat(automatic.actor()).isNull();
        assertThat(automatic.workItemId()).isEqualTo(WORK_ITEM);
        assertThat(automatic.detail()).containsEntry("commit", "c2");
        assertThat(posted.detail()).containsOnlyKeys("repository", "commit", "url", "flaky");
    }
}
