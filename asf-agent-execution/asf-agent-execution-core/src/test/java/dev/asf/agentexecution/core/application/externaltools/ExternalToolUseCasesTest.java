package dev.asf.agentexecution.core.application.externaltools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.ExternalToolList;
import dev.asf.agentexecution.core.ExternalToolOffers;
import dev.asf.agentexecution.core.ExternalToolRejection;
import dev.asf.agentexecution.core.ExternalToolRejection.Kind;
import dev.asf.agentexecution.core.InMemoryExternalTools;
import dev.asf.agentexecution.core.application.approveexternaltool.ApproveExternalToolCommand;
import dev.asf.agentexecution.core.application.approveexternaltool.ApproveExternalToolCommandHandler;
import dev.asf.agentexecution.core.application.findexternaltools.FindExternalToolsQuery;
import dev.asf.agentexecution.core.application.findexternaltools.FindExternalToolsQueryHandler;
import dev.asf.agentexecution.core.application.observetoolserver.ObserveToolServerCommand;
import dev.asf.agentexecution.core.application.observetoolserver.ObserveToolServerCommand.SeenTool;
import dev.asf.agentexecution.core.application.observetoolserver.ObserveToolServerCommandHandler;
import dev.asf.agentexecution.core.application.withdrawexternaltool.WithdrawExternalToolCommand;
import dev.asf.agentexecution.core.application.withdrawexternaltool.WithdrawExternalToolCommandHandler;
import dev.asf.agentexecution.core.domain.event.ExternalToolWithheldEvent;
import dev.asf.agentexecution.core.domain.model.ExternalToolState;
import dev.asf.toolgateway.api.ToolServer;
import dev.asf.toolgateway.api.ToolServers;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** ada is a security approver, oli an operator without the role, and rita neither. */
class ExternalToolUseCasesTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
    private static final Map<String, Object> SCHEMA = Map.of("type", "object", "properties", Map.of());

    private final InMemoryExternalTools tools = new InMemoryExternalTools();
    private final ToolServers servers = new ToolServers(Map.of(
            "docs",
            new ToolServer(
                    "docs", URI.create("https://docs.test/mcp"), null, null, List.of("search", "get"),
                    Duration.ofSeconds(1))));
    private final ObserveToolServerCommandHandler observe = new ObserveToolServerCommandHandler(tools, servers, CLOCK);
    private final ApproveExternalToolCommandHandler approve =
            new ApproveExternalToolCommandHandler(tools, servers, "ada"::equals, CLOCK);
    private final WithdrawExternalToolCommandHandler withdraw =
            new WithdrawExternalToolCommandHandler(tools, "ada"::equals, "oli"::equals, CLOCK);

    @Test
    void recordsAChangeOnceHoweverOftenItIsSeen() {
        see("Searches", SCHEMA, true);
        assertEquals(ExternalToolState.WAITING, state());
        assertTrue(tools.published.isEmpty());
        assertNull(approval("ada", digest(), true, "Reads only"));
        assertEquals(ExternalToolState.OFFERED, state());

        see("Searches and more", SCHEMA, true);
        see("Searches and more", SCHEMA, true);

        assertEquals(ExternalToolState.CHANGED, state());
        assertEquals(1, tools.published.stream().filter(ExternalToolWithheldEvent.class::isInstance).count());

        see("Searches", SCHEMA, true);
        assertEquals(ExternalToolState.OFFERED, state());
    }

    @Test
    void refusesAServerOrAToolThatIsNotConfigured() {
        var seen = new SeenTool("delete", "Deletes", SCHEMA, false);

        assertFalse(observe.handle(new ObserveToolServerCommand("wiki", List.of(), null)).isSuccess());
        assertFalse(observe.handle(new ObserveToolServerCommand("docs", List.of(seen), null)).isSuccess());
        assertTrue(tools.all().isEmpty());
    }

    @Test
    void leavesTheToolsAsTheyWereOnAProblem() {
        see("Searches", SCHEMA, true);

        observe.handle(new ObserveToolServerCommand("docs", List.of(), "Connection refused"));

        var contact = tools.contacts().getFirst();
        assertEquals("Connection refused", contact.problem());
        assertEquals(CLOCK.instant(), contact.lastContact());
        assertEquals(1, tools.all().size());
    }

    @Test
    void refusesAnApprovalWithItsReason() {
        see("Searches", SCHEMA, true);
        var digest = digest();

        assertRefused(Kind.NOT_ALLOWED, "security", approval("oli", digest, true, "ok"));
        assertRefused(Kind.INCOMPLETE, "reason", approval("ada", digest, true, " "));
        assertRefused(Kind.INCOMPLETE, "digest", approval("ada", null, true, "ok"));
        assertRefused(Kind.INCOMPLETE, "reads", approval("ada", digest, false, "ok"));
        assertRefused(Kind.REFUSED, digest, approval("ada", "0".repeat(64), true, "ok"));
        assertRefused(Kind.UNKNOWN_TOOL, "docs__delete", approval("ada", "docs__delete", digest, true, "ok"));
        assertRefused(Kind.UNKNOWN_TOOL, "not listed", approval("ada", "docs__get", digest, true, "ok"));
        assertEquals(ExternalToolState.WAITING, state());
    }

    @Test
    void refusesADefinitionThatDoesNotAllowIt() {
        see("Writes", SCHEMA, false);
        assertRefused(Kind.REFUSED, "changes something", approval("ada", digest(), true, "ok"));

        see("x".repeat(4_001), SCHEMA, true);
        assertRefused(Kind.REFUSED, "4001 characters", approval("ada", digest(), true, "ok"));

        see("Large", Map.of("type", "object", "description", "y".repeat(33_000)), true);
        assertRefused(Kind.REFUSED, "bytes", approval("ada", digest(), true, "ok"));

        see("No object", Map.of("type", "string"), true);
        assertRefused(Kind.REFUSED, "object", approval("ada", digest(), true, "ok"));

        see("Outside", Map.of("type", "object", "properties", Map.of("a", Map.of("$ref", "https://x.test/s"))), true);
        assertRefused(Kind.REFUSED, "outside", approval("ada", digest(), true, "ok"));

        see("Inside", Map.of("type", "object", "properties", Map.of("a", Map.of("$ref", "#/$defs/a"))), null);
        assertNull(approval("ada", digest(), true, "The server says nothing, and I read it"));
    }

    @Test
    void letsAnOperatorOrASecurityApproverWithdraw() {
        see("Searches", SCHEMA, true);
        assertRefused(Kind.UNKNOWN_TOOL, "no approval", withdrawal("oli", "Leaks"));
        approval("ada", digest(), true, "ok");

        assertRefused(Kind.NOT_ALLOWED, "operator", withdrawal("rita", "Leaks"));
        assertRefused(Kind.INCOMPLETE, "reason", withdrawal("oli", null));
        assertNull(withdrawal("oli", "Leaks"));
        assertNull(withdrawal("oli", "Again"));
        assertEquals(ExternalToolState.WITHDRAWN, state());

        // The definition that was approved before does not bring it back.
        see("Other", SCHEMA, true);
        see("Searches", SCHEMA, true);
        assertEquals(ExternalToolState.WITHDRAWN, state());
        approval("ada", digest(), true, "Fixed");
        assertEquals(ExternalToolState.OFFERED, state());
    }

    @Test
    void listsEveryConfiguredToolWithBothDefinitions() {
        see("Searches", SCHEMA, null);
        approval("ada", digest(), true, "ok");
        see("Searches more", SCHEMA, null);

        ExternalToolList list = new FindExternalToolsQueryHandler(tools, new ExternalToolOffers(servers, tools))
                .handle(new FindExternalToolsQuery())
                .getResponse();

        var listed = list.servers().getFirst().tools();
        assertEquals(List.of("docs__get", "docs__search"), listed.stream().map(ExternalToolList.Tool::name).toList());
        assertNull(listed.getFirst().state());
        var search = listed.getLast();
        assertEquals("Searches", search.approved().definition().description());
        assertEquals("Searches more", search.present().definition().description());
        assertNull(search.present().definition().readOnlyHint());
    }

    private void see(String description, Map<String, Object> schema, Boolean readOnly) {
        var seen = new SeenTool("search", description, schema, readOnly);
        assertTrue(observe.handle(new ObserveToolServerCommand("docs", List.of(seen), null)).isSuccess());
    }

    private String digest() {
        return tools.all().getFirst().seenDigest();
    }

    private ExternalToolState state() {
        return tools.all().getFirst().state();
    }

    private ExternalToolRejection approval(String actor, String digest, boolean readOnly, String reason) {
        return approval(actor, "docs__search", digest, readOnly, reason);
    }

    private ExternalToolRejection approval(
            String actor, String tool, String digest, boolean readOnly, String reason) {
        var response = approve.handle(new ApproveExternalToolCommand(tool, digest, readOnly, reason, actor));
        return response.isSuccess() ? null : (ExternalToolRejection) response.getResponse();
    }

    private ExternalToolRejection withdrawal(String actor, String reason) {
        var response = withdraw.handle(new WithdrawExternalToolCommand("docs__search", reason, actor));
        return response.isSuccess() ? null : (ExternalToolRejection) response.getResponse();
    }

    private static void assertRefused(Kind kind, String mentions, ExternalToolRejection rejection) {
        assertEquals(kind, rejection.kind());
        assertTrue(rejection.message().contains(mentions), rejection.message());
    }
}
