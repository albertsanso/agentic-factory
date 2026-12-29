package dev.asf.agentexecution.client;

import dev.asf.agentexecution.api.ToolCallAnswer;
import dev.asf.agentexecution.api.ToolCallLedger;
import dev.asf.agentexecution.api.ToolCallReport;
import dev.asf.agentexecution.api.ToolCallRequest;
import dev.asf.platform.security.RepeatedCall;
import org.springframework.web.client.RestClient;

public class HttpToolCallLedger implements ToolCallLedger {

    private final RestClient http;

    public HttpToolCallLedger(RestClient http) {
        this.http = http;
    }

    @Override
    public ToolCallAnswer admit(ToolCallRequest request) {
        // With the ID that the model gave the call, the ledger admits it once: a repeat of a call that was admitted says
        // that its outcome is unknown. Without one it would be admitted again.
        var answer = request.callId() == null ? ask(request) : RepeatedCall.of(() -> ask(request));
        if (answer == null || answer.decision() == null) {
            throw new IllegalStateException("The ledger gave no decision on a call of " + request.tool());
        }
        return answer;
    }

    private ToolCallAnswer ask(ToolCallRequest request) {
        return http.post()
                .uri("/runs/{id}/attempts/{attempt}/tool-calls", request.runId().value(), request.attempt())
                .body(request)
                .retrieve()
                .body(ToolCallAnswer.class);
    }

    @Override
    public void finish(ToolCallReport report) {
        http.put()
                .uri(
                        "/runs/{id}/attempts/{attempt}/tool-calls/{toolCallId}/outcome",
                        report.runId().value(),
                        report.attempt(),
                        report.toolCallId())
                .body(report)
                .retrieve()
                .toBodilessEntity();
    }
}
