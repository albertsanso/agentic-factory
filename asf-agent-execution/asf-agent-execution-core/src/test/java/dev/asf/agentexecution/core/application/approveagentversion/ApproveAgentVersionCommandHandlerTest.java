package dev.asf.agentexecution.core.application.approveagentversion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.AgentDefinitionCheck.Problem;
import dev.asf.agentexecution.core.InMemoryVersions;
import dev.asf.agentexecution.core.VersionRejection;
import dev.asf.agentexecution.core.application.declineagentversion.DeclineAgentVersionCommand;
import dev.asf.agentexecution.core.application.declineagentversion.DeclineAgentVersionCommandHandler;
import dev.asf.agentexecution.core.application.findversionrefusal.FindVersionRefusalQuery;
import dev.asf.agentexecution.core.application.findversionrefusal.FindVersionRefusalQueryHandler;
import dev.asf.agentexecution.core.domain.event.AgentVersionApprovedEvent;
import dev.asf.agentexecution.core.domain.event.AgentVersionDeclinedEvent;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Approving and declining: a version is decided once. */
class ApproveAgentVersionCommandHandlerTest {

    private static final Clock CLOCK = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);

    /** Published by ann. */
    private final PublishedVersion waiting = InMemoryVersions.published("coder", "1.0.1000", VersionApproval.WAITING);

    private final InMemoryVersions versions = InMemoryVersions.of("coder", "1.0.0");

    ApproveAgentVersionCommandHandlerTest() {
        versions.versions.add(waiting);
    }

    @Test
    void aSecondPersonApprovesIt() {
        assertTrue(approve("1.0.1000", "bob").isEmpty());

        assertEquals(VersionApproval.APPROVED, waiting.approval());
        assertEquals("bob", waiting.decidedBy());
        assertEquals(Instant.EPOCH, waiting.decidedAt());
        assertInstanceOf(AgentVersionApprovedEvent.class, waiting.getEvents().iterator().next());
        assertEquals(Optional.empty(), refusal("1.0.1000"));
    }

    @Test
    void thePublisherDeclinesButDoesNotApprove() {
        assertEquals(
                refused("You published coder@1.0.1000: another operator must approve it"), approve("1.0.1000", "ann"));
        assertEquals(VersionApproval.WAITING, waiting.approval());
        assertTrue(refusal("1.0.1000").orElseThrow().contains("waits for the approval"));

        assertTrue(decline("1.0.1000", "ann", " A mistake ").isEmpty());

        assertEquals(VersionApproval.DECLINED, waiting.approval());
        assertEquals("A mistake", waiting.declineReason());
        assertInstanceOf(AgentVersionDeclinedEvent.class, waiting.getEvents().iterator().next());
        assertEquals(Optional.of("coder@1.0.1000 was declined by ann"), refusal("1.0.1000"));
    }

    @Test
    void aSecondDecisionIsRefused() {
        approve("1.0.1000", "bob");

        assertEquals(refused("coder@1.0.1000 was approved by bob already"), approve("1.0.1000", "cid"));
        assertEquals(refused("coder@1.0.1000 was approved by bob already"), decline("1.0.1000", "cid", "why"));
        assertEquals(VersionApproval.APPROVED, waiting.approval());
    }

    @Test
    void aDeclineNeedsAReason() {
        assertEquals(
                Optional.of(new VersionRejection.Invalid(List.of(new Problem("reason", "reason is required")))),
                decline("1.0.1000", "bob", " "));
        assertEquals(VersionApproval.WAITING, waiting.approval());
    }

    @Test
    void oneFromAFolderNeedsNoDecisionAndAnUnknownOneIsNotFound() {
        assertEquals(refused("coder@1.0.0 needs no approval"), approve("1.0.0", "bob"));
        assertEquals(refused("coder@1.0.0 needs no approval"), decline("1.0.0", "bob", "why"));
        for (var unknown : List.of("9.9.9", "one")) {
            assertEquals(Optional.of(new VersionRejection.NotFound()), approve(unknown, "bob"));
            assertEquals(Optional.of(new VersionRejection.NotFound()), decline(unknown, "bob", "why"));
            assertEquals(Optional.of("There is no published version coder@" + unknown), refusal(unknown));
        }
    }

    private static Optional<Object> refused(String reason) {
        return Optional.of(new VersionRejection.Refused(reason));
    }

    /** Empty if it was done. */
    private Optional<Object> approve(String version, String actor) {
        var response = new ApproveAgentVersionCommandHandler(versions, CLOCK)
                .handle(new ApproveAgentVersionCommand("coder", version, actor));
        return response.isSuccess() ? Optional.empty() : Optional.of(response.getResponse());
    }

    private Optional<Object> decline(String version, String actor, String reason) {
        var response = new DeclineAgentVersionCommandHandler(versions, CLOCK)
                .handle(new DeclineAgentVersionCommand("coder", version, actor, reason));
        return response.isSuccess() ? Optional.empty() : Optional.of(response.getResponse());
    }

    private Optional<String> refusal(String version) {
        return new FindVersionRefusalQueryHandler(versions)
                .handle(new FindVersionRefusalQuery("coder", version))
                .getResponse();
    }
}
