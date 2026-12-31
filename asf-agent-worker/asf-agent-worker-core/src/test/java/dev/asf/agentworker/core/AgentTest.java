package dev.asf.agentworker.core;

import dev.asf.agentexecution.api.FailureCause;
import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentworker.core.domain.model.AgentLimits;
import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.LlmException;
import dev.asf.llmgateway.api.ToolCall;
import dev.asf.llmgateway.api.ToolOutput;
import dev.asf.llmgateway.api.Turn;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentTest {

    private static final String DONE = """
            {"outcome": "done", "summary": "s", "output": "o"}""";

    private final Deque<Completion> answers = new ArrayDeque<>();
    private final List<CompletionRequest> requests = new ArrayList<>();

    private final FakeToolbox toolbox = new FakeToolbox();
    private final Agent agent = new Agent(
            request -> {
                requests.add(request);
                return answers.remove();
            },
            toolbox,
            new AgentLimits(4, 1, Duration.ofMillis(1)));

    @Test
    void returnsTheOutputAndPassesEarlierStagesToTheModel() {
        answers.add(completed("""
                {"outcome": "done", "summary": "Tested", "output": "# Tests"}"""));

        assertEquals(new RunResult.Succeeded("Tested", "# Tests"), perform(run("tester")));

        var prompt = requests.getFirst().conversation().getFirst().user();
        assertTrue(prompt.contains("Add a health endpoint"));
        assertTrue(prompt.contains("class Health {}"));
    }

    @Test
    void namesTheAttemptOfTheClaimInEveryRequest() {
        answers.add(toolCalls("t1"));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o"}"""));

        perform(run("tester"));

        assertEquals(2, requests.size());
        requests.forEach(request -> assertEquals(1, request.attempt()));
    }

    @Test
    void sendsThePromptOfTheClaimToTheModel() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o"}"""));

        perform(run("tester"));

        assertTrue(requests.getFirst().system().startsWith("You test."));
    }

    @Test
    void explainsPlaceholdersInTheRulesOfBothKindsOfReport() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o"}"""));

        perform(run("tester"));

        var rules = requests.getFirst().system();
        assertTrue(rules.contains("[redacted:"));
        assertTrue(rules.contains("Use it\nunchanged"));
        assertTrue(rules.contains("your tool calls get the real value"));
    }

    @Test
    void reportsTheRiskThatTheAgentRaises() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": 3,
                 "risk_reason": "It decides who may log in"}"""));
        answers.add(completed("""
                {"outcome": "defects", "summary": "s", "output": "o", "risk_tier": 2, "risk_reason": "Loses data"}"""));

        assertEquals(
                new RunResult.Succeeded("s", "o", new RiskClaim(new RiskTier(3), "It decides who may log in")),
                perform(run("tester")));
        assertEquals(
                new RunResult.DefectsFound("s", "o", new RiskClaim(new RiskTier(2), "Loses data")),
                perform(run("tester")));
        var rules = requests.getFirst().system();
        assertTrue(rules.contains("risk_tier"));
    }

    @Test
    void claimsNothingWhenTheAgentSaysNone() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": "none", "risk_reason": ""}"""));

        assertEquals(new RunResult.Succeeded("s", "o"), perform(run("tester")));
    }

    @Test
    void asksAgainForAClaimWithoutAReasonOrWithAnUnknownTier() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": 3, "risk_reason": " "}"""));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": 3, "risk_reason": "Payments"}"""));

        assertEquals(
                new RunResult.Succeeded("s", "o", new RiskClaim(new RiskTier(3), "Payments")), perform(run("tester")));
        assertTrue(requests.getLast().conversation().getLast().user().contains("required format"));

        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": 4, "risk_reason": "Very"}"""));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o", "risk_tier": "high", "risk_reason": "Very"}"""));
        assertInstanceOf(RunResult.Failed.class, perform(run("tester")));
    }

    @Test
    void failsWhenTheAgentIsBlocked() {
        answers.add(completed("""
                {"outcome": "blocked", "summary": "Which port?", "output": ""}"""));

        assertEquals(new RunResult.Failed("Which port?", FailureCause.AGENT, true), perform(run("tester")));
    }

    @Test
    void reportsDefectsWithTheirFindings() {
        answers.add(completed("""
                {"outcome": "defects", "summary": "Wrong status", "output": "Health.java returns 500"}"""));

        assertEquals(
                new RunResult.DefectsFound("Wrong status", "Health.java returns 500"), perform(run("tester")));
    }

    @Test
    void asksAgainForDefectsWithoutFindings() {
        answers.add(completed("""
                {"outcome": "defects", "summary": "Wrong", "output": "  "}"""));
        answers.add(completed("""
                {"outcome": "defects", "summary": "Wrong", "output": "Health.java returns 500"}"""));

        assertEquals(new RunResult.DefectsFound("Wrong", "Health.java returns 500"), perform(run("tester")));
        assertTrue(requests.getLast().conversation().getLast().user().contains("required format"));
    }

    @Test
    void marksTheEarlierReportThatFoundDefects() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o"}"""));

        perform(run(
                "tester",
                new StageOutput("implement", "coder", "class Health {}", false),
                new StageOutput("test", "tester", "It returns 500", true)));

        var prompt = requests.getFirst().conversation().getFirst().user();
        assertTrue(prompt.contains("<previous_stage name=\"implement\" agent=\"coder\">"));
        assertTrue(prompt.contains("<previous_stage name=\"test\" agent=\"tester\" defects_found=\"true\">"));
    }

    @Test
    void repairsATruncatedAnswerOnce() {
        answers.add(new Completion("{\"outcome\": \"do", List.of(), "{}", Completion.Outcome.TRUNCATED, "m", 1, 1));
        answers.add(completed("""
                {"outcome": "done", "summary": "Short", "output": "ok"}"""));

        assertEquals(new RunResult.Succeeded("Short", "ok"), perform(run("tester")));
        assertTrue(requests.getLast().conversation().getLast().user().contains("cut off"));
    }

    @Test
    void givesUpAfterTwoUnusableAnswers() {
        answers.add(completed("not json"));
        answers.add(completed("{}"));

        assertInstanceOf(RunResult.Failed.class, perform(run("tester")));
        assertEquals(2, requests.size());
    }

    @Test
    void failsWhenTheModelRefuses() {
        answers.add(new Completion("", List.of(), "{}", Completion.Outcome.REFUSED, "m", 1, 0));

        assertEquals(new RunResult.Failed("The model declined the task", FailureCause.AGENT), perform(run("tester")));
    }

    @Test
    void blamesTheAgentForAUsedUpBudgetAndTheFactoryForTheGateway() {
        assertEquals(
                new RunResult.Failed("The budget is used up", FailureCause.AGENT),
                failWith(LlmException.budgetUsedUp("The budget is used up", null)));
        assertEquals(
                new RunResult.Failed("No such model", FailureCause.FACTORY),
                failWith(new LlmException("No such model", false, null)));
        // One that may work later is thrown, and the run is tried again.
        assertThrows(LlmException.class, () -> failWith(new LlmException("not reachable", true, null)));
    }

    private RunResult failWith(LlmException failure) {
        var unreachable = new Agent(
                request -> {
                    throw failure;
                },
                toolbox,
                new AgentLimits(4, 1, Duration.ofMillis(1)));
        try {
            return unreachable.perform(run("tester"));
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void failsWithoutAPromptAndWithoutCallingTheModel() {
        assertInstanceOf(RunResult.Failed.class, perform(run("architect")));
        assertTrue(requests.isEmpty());
    }

    @Test
    void runsToolsAndOnlyEverAddsToTheConversation() {
        answers.add(toolCalls("a", "b"));
        answers.add(toolCalls("c"));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "output": "o"}"""));

        assertEquals(new RunResult.Succeeded("s", "o"), perform(run("tester")));

        assertEquals(
                List.of("a", "b", "c"), toolbox.calls.stream().map(ToolCall::id).toList());
        var last = requests.getLast().conversation();
        assertEquals(
                List.of(
                        last.getFirst(),
                        Turn.assistant("raw [a, b]"),
                        Turn.toolOutputs(List.of(
                                new ToolOutput("a", "output 1", false), new ToolOutput("b", "output 2", false))),
                        Turn.assistant("raw [c]"),
                        Turn.toolOutputs(List.of(new ToolOutput("c", "output 3", false)))),
                last);
        assertEquals(last.subList(0, 3), requests.get(1).conversation());
        assertTrue(toolbox.closed);
    }

    @Test
    void stopsAfterTheAllowedNumberOfModelCalls() {
        for (int i = 0; i < 4; i++) {
            answers.add(toolCalls("x"));
        }

        assertEquals(new RunResult.Failed("Not finished after 4 model calls", FailureCause.AGENT), perform(run("tester")));
    }

    @Test
    void leavesTheRunToAnotherAttemptWhenTheSandboxIsLost() {
        toolbox.broken = true;
        answers.add(toolCalls("a"));

        assertThrows(ToolsUnavailableException.class, () -> perform(run("tester")));
        assertTrue(toolbox.closed);
    }

    private static final String REPORT_SCHEMA = """
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object",
             "properties": {"output": {"type": "string"}, "defectsFound": {"type": "boolean"}},
             "required": ["output", "defectsFound"], "additionalProperties": false}""";

    @Test
    void givesTheModelTheSchemaOfTheReportInPlaceOfTheOutputField() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "report": {"output": "# Tests", "defectsFound": false}}"""));

        perform(typed());

        @SuppressWarnings("unchecked")
        var properties = (Map<String, Object>) requests.getFirst().outputSchema().get("properties");
        assertTrue(properties.containsKey("report"));
        assertTrue(!properties.containsKey("output"));
        @SuppressWarnings("unchecked")
        var report = (Map<String, Object>) properties.get("report");
        assertTrue(!report.containsKey("$schema"));
        assertEquals(List.of("output", "defectsFound"), report.get("required"));
        assertTrue(requests.getFirst().system().contains("- report:"));
    }

    @Test
    void returnsTheReportThatFollowsItsSchema() {
        answers.add(completed("""
                {"outcome": "done", "summary": "Tested", "report": {"output": "# Tests", "defectsFound": false},
                 "risk_tier": "none"}"""));

        assertEquals(
                new RunResult.Succeeded("Tested", "# Tests", null, "{\"output\":\"# Tests\",\"defectsFound\":false}"),
                perform(typed()));
    }

    @Test
    void returnsTheDefectsOfAReportThatSaysSo() {
        answers.add(completed("""
                {"outcome": "defects", "summary": "Broken", "report": {"output": "NPE in Health", "defectsFound": true}}"""));

        assertEquals(
                new RunResult.DefectsFound("Broken", "NPE in Health", null, "{\"output\":\"NPE in Health\",\"defectsFound\":true}"),
                perform(typed()));
    }

    @Test
    void asksToRepairAReportThatBreaksItsSchemaAndThenAcceptsTheRepair() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "report": {"output": 5}}"""));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "report": {"output": "fine", "defectsFound": false}}"""));

        var result = perform(typed());

        assertInstanceOf(RunResult.Succeeded.class, result);
        assertEquals(2, requests.size());
        var request = requests.getLast().conversation().getLast().user();
        assertTrue(request.contains("Your report does not follow its schema"), request);
        assertTrue(request.contains("output"), request);
    }

    @Test
    void failsTheRunWhenTheRepairBreaksTheSchemaToo() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "report": {"output": 5}}"""));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "report": {"defectsFound": false}}"""));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "report": {"output": "never asked", "defectsFound": false}}"""));

        var failed = assertInstanceOf(RunResult.Failed.class, perform(typed()));
        assertEquals(2, requests.size());
        assertTrue(failed.reason().startsWith("No usable answer after 2 attempts: the report of type report@1.0.0 breaks its schema:"), failed.reason());
        assertTrue(failed.reason().contains("output"), failed.reason());
    }

    @Test
    void sendsTheSchemaOfReportTwoAndAsksAgainForAnUnknownSeverity() throws java.io.IOException {
        var schema = java.nio.file.Files.readString(
                java.nio.file.Path.of("../../config/artifact-types/report/2.0.0.json"));
        var finding = "{\"severity\": \"%s\", \"category\": \"c\", \"path\": \"A\", \"line\": 1, "
                + "\"problem\": \"p\", \"consequence\": \"q\"}";
        var answer = "{\"outcome\": \"defects\", \"summary\": \"s\", \"report\": "
                + "{\"output\": \"\", \"defectsFound\": true, \"findings\": [%s]}}";
        answers.add(completed(answer.formatted(finding.formatted("critical"))));
        answers.add(completed(answer.formatted(finding.formatted("high"))));

        var result = perform(typed("2.0.0", schema));

        assertInstanceOf(RunResult.DefectsFound.class, result);
        @SuppressWarnings("unchecked")
        var properties = (Map<String, Object>) requests.getFirst().outputSchema().get("properties");
        @SuppressWarnings("unchecked")
        var report = (Map<String, Object>) properties.get("report");
        assertEquals(List.of("output", "defectsFound", "findings"), report.get("required"));
        assertTrue(requests.getLast().conversation().getLast().user().contains("severity"));
    }

    @Test
    void failsARunWhoseReleaseNotesStayMalformed() throws java.io.IOException {
        var schema = java.nio.file.Files.readString(
                java.nio.file.Path.of("../../config/artifact-types/release-notes/1.0.0.json"));
        var claim = run("tester");
        var run = new ClaimedRun(
                claim.runId(), 1, "token", claim.task(), claim.previous(), claim.lease(),
                new dev.asf.agentexecution.api.ReportType("release-notes", "1.0.0", schema));
        var unnamed = """
                {"outcome": "done", "summary": "s", "report":
                 {"summary": "S", "sections": [{"title": "New", "entries": [{"text": "Limits", "workItems": []}]}]}}""";
        answers.add(completed(unnamed));
        answers.add(completed(unnamed));

        var failed = assertInstanceOf(RunResult.Failed.class, perform(run));

        assertTrue(failed.reason().contains("release-notes@1.0.0 breaks its schema"), failed.reason());
        // Claude refuses a request whose output schema has such a bound, though the report is held to it.
        var sent = requests.getFirst().outputSchema().toString();
        assertTrue(sent.contains("sections") && !sent.contains("maxItems"), sent);
    }

    @Test
    void asksAgainForAnUnknownStateOfAnEarlierFinding() throws java.io.IOException {
        var schema = java.nio.file.Files.readString(
                java.nio.file.Path.of("../../config/artifact-types/report/3.0.0.json"));
        var answer = "{\"outcome\": \"done\", \"summary\": \"s\", \"report\": "
                + "{\"output\": \"x\", \"defectsFound\": false, \"findings\": [], \"suggestedTests\": [], "
                + "\"earlierFindings\": [{\"id\": 1, \"state\": \"%s\", \"reason\": \"r\"}]}}";
        answers.add(completed(answer.formatted("ignored")));
        answers.add(completed(answer.formatted("fixed")));

        assertInstanceOf(RunResult.Succeeded.class, perform(typed("3.0.0", schema)));
        assertTrue(requests.getLast().conversation().getLast().user().contains("earlierFindings"));
    }

    @Test
    void asksAgainWhenTheReportContradictsTheOutcome() {
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "report": {"output": "x", "defectsFound": true}}"""));
        answers.add(completed("""
                {"outcome": "done", "summary": "s", "report": {"output": "x", "defectsFound": false}}"""));

        assertInstanceOf(RunResult.Succeeded.class, perform(typed()));
        assertTrue(requests.getLast().conversation().getLast().user().contains("defectsFound"));
    }

    @Test
    void needsNoReportWhenBlocked() {
        answers.add(completed("""
                {"outcome": "blocked", "summary": "The task contradicts the code"}"""));

        assertEquals(new RunResult.Failed("The task contradicts the code", FailureCause.AGENT, true), perform(typed()));
    }

    @Test
    void appendsASummaryAndTheSamePromptAndKeepsAllEarlierTurns() {
        answers.add(toolCalls("t1"));
        answers.add(compacted("first"));
        answers.add(toolCalls("t2"));
        answers.add(compacted("second"));
        answers.add(completed(DONE));

        assertInstanceOf(RunResult.Succeeded.class, perform(run("tester"), 5));

        var before = requests.get(1).conversation();
        var after = requests.get(2).conversation();
        var prompt = before.getFirst();
        assertEquals(before, after.subList(0, before.size()));
        assertEquals(List.of(Turn.assistant("first"), prompt), after.subList(before.size(), after.size()));
        var twice = requests.get(4).conversation();
        assertEquals(requests.get(3).conversation(), twice.subList(0, twice.size() - 2));
        assertEquals(List.of(Turn.assistant("second"), prompt), twice.subList(twice.size() - 2, twice.size()));
        requests.forEach(request -> assertEquals(true, request.mayCompact()));
    }

    @Test
    void putsTheContextPackAfterTheTaskAndBeforeTheEarlierReports() {
        toolbox.pack = "<repository-context-1>\nUse tabs.\n</repository-context-1>";
        answers.add(completed(DONE));

        perform(run("tester"));

        var prompt = requests.getFirst().conversation().getFirst().user();
        assertTrue(prompt.contains("</task>\n\n" + toolbox.pack + "\n\n<previous_stage"), prompt);
        assertEquals(List.of("Add a health endpoint"), toolbox.packRequests);
    }

    @Test
    void sendsTheSamePromptAsBeforeForARunWithoutAPack() {
        answers.add(completed(DONE));

        perform(run("tester"));

        var prompt = requests.getFirst().conversation().getFirst().user();
        assertTrue(prompt.startsWith("<task>\nAdd a health endpoint\n</task>\n\n<previous_stage"), prompt);
    }

    @Test
    void repeatsThePackAfterACompactionWithoutAskingAgain() {
        toolbox.pack = "the pack";
        answers.add(compacted("first"));
        answers.add(completed(DONE));

        perform(run("tester"));

        var conversation = requests.getLast().conversation();
        assertEquals(conversation.getFirst(), conversation.getLast());
        assertTrue(conversation.getLast().user().contains("the pack"));
        assertEquals(1, toolbox.packRequests.size());
    }

    @Test
    void waitsForThePackWhileTheSandboxCannotBeReached() {
        toolbox.pack = "the pack";
        toolbox.failuresToPack = 3;
        answers.add(completed(DONE));

        assertInstanceOf(RunResult.Succeeded.class, perform(run("tester")));

        assertEquals(4, toolbox.packRequests.size());
        assertEquals(1, requests.size());
        assertTrue(requests.getFirst().conversation().getFirst().user().contains("the pack"));
    }

    @Test
    void makesNoModelCallWhenThereIsNoPackWithinTheLimit() {
        toolbox.failuresToPack = Integer.MAX_VALUE;
        var impatient = new Agent(
                request -> {
                    requests.add(request);
                    return answers.remove();
                },
                toolbox,
                new AgentLimits(4, 1, Duration.ofMillis(1), Duration.ofMillis(20)));

        assertThrows(ToolsUnavailableException.class, () -> impatient.perform(run("tester")));

        assertTrue(toolbox.packRequests.size() > 1);

        assertEquals(List.of(), requests);
        assertTrue(toolbox.closed);
    }

    @Test
    void asksForNoSummaryInTheTenCallsAfterAFailedOne() {
        answers.add(new Completion("", List.of(), "no summary", Completion.Outcome.NOT_COMPACTED, "m", 1, 1));
        for (int i = 0; i < 11; i++) {
            answers.add(toolCalls("t" + i));
        }
        answers.add(completed(DONE));

        assertInstanceOf(RunResult.Succeeded.class, perform(run("tester"), 13));

        assertEquals(requests.get(0).conversation(), requests.get(1).conversation());
        assertEquals(
                List.of(true, false, false, false, false, false, false, false, false, false, false, true, true),
                requests.stream().map(CompletionRequest::mayCompact).toList());
    }

    @Test
    void countsBothOutcomesAsModelCallsButNotAsUnusableAnswers() {
        answers.add(compacted("summary"));
        answers.add(new Completion("", List.of(), "{}", Completion.Outcome.NOT_COMPACTED, "m", 1, 1));
        answers.add(completed("not json"));
        answers.add(completed(DONE));

        assertInstanceOf(RunResult.Succeeded.class, perform(run("tester"), 4));

        answers.add(compacted("summary"));
        answers.add(new Completion("", List.of(), "{}", Completion.Outcome.NOT_COMPACTED, "m", 1, 1));
        assertEquals(new RunResult.Failed("Not finished after 2 model calls", FailureCause.AGENT), perform(run("tester"), 2));
    }

    private static Completion compacted(String turn) {
        return new Completion("summary", List.of(), turn, Completion.Outcome.COMPACTED, "m", 1, 1);
    }

    /** As {@link #perform(ClaimedRun)}, with another limit of model calls. */
    private RunResult perform(ClaimedRun run, int modelCalls) {
        var limited = new Agent(
                request -> {
                    requests.add(request);
                    return answers.remove();
                },
                toolbox,
                new AgentLimits(modelCalls, 1, Duration.ofMillis(1)));
        try {
            return limited.perform(run);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ClaimedRun typed() {
        return typed("1.0.0", REPORT_SCHEMA);
    }

    private static ClaimedRun typed(String version, String schema) {
        var claim = run("tester");
        return new ClaimedRun(
                claim.runId(), 1, "token", claim.task(), claim.previous(), claim.lease(),
                new dev.asf.agentexecution.api.ReportType("report", version, schema));
    }

    private static Completion toolCalls(String... ids) {
        var calls = Stream.of(ids)
                .map(id -> new ToolCall(id, "read_file", Map.of()))
                .toList();
        return new Completion(
                "", calls, "raw " + List.of(ids), Completion.Outcome.TOOL_CALLS, "m", 1, 1);
    }

    private RunResult perform(ClaimedRun run) {
        try {
            return agent.perform(run);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Completion completed(String text) {
        return new Completion(text, List.of(), "raw " + text, Completion.Outcome.COMPLETED, "m", 1, 1);
    }

    private static ClaimedRun run(String role) {
        return run(role, new StageOutput("implement", "coder", "class Health {}", false));
    }

    private static ClaimedRun run(String role, StageOutput... previous) {
        var task = new AgentTask(new WorkItemId(UUID.randomUUID()), "test", role, "demo", "Add a health endpoint",
                role.equals("tester") ? "You test." : null);
        return new ClaimedRun(
                new RunId(UUID.randomUUID()),
                1,
                "token",
                task,
                List.of(previous),
                Duration.ofSeconds(60));
    }
}
