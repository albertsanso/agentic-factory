package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.changedelivery.api.DeliveryFailed;
import dev.asf.changedelivery.api.PullRequestFeedback;
import dev.asf.changedelivery.api.FeedbackKind;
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
        }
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
                new DeliveryFailed(WORK_ITEM, RUN, "SECRET reason"),
                new WorkItemBlocked(WORK_ITEM, "repo", "SECRET reason"),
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
    void aGateDecisionNamesTheApprover() {
        var mapped = AuditEvents.of(new GateDecided(
                        UUID.randomUUID(), WORK_ITEM, "test", RUN, false, "bob", "no", Instant.EPOCH))
                .orElseThrow();

        assertThat(mapped.actor()).isEqualTo("bob");
        assertThat(mapped.detail()).containsEntry("approved", false);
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
}
