package dev.asf.agentexecution.client;

import dev.asf.agentexecution.api.ToolCallAnswer;
import dev.asf.agentexecution.api.ToolCallLedger;
import dev.asf.agentexecution.api.ToolCallReport;
import dev.asf.agentexecution.api.ToolCallRequest;
import org.springframework.web.client.RestClient;

public class HttpToolCallLedger implements ToolCallLedger {

    private final RestClient http;

    public HttpToolCallLedger(RestClient http) {
        this.http = http;
    }

    @Override
    public ToolCallAnswer admit(ToolCallRequest request) {
        var answer = http.post()
                .uri("/runs/{id}/attempts/{attempt}/tool-calls", request.runId().value(), request.attempt())
                .body(request)
                .retrieve()
                .body(ToolCallAnswer.class);
        if (answer == null || answer.decision() == null) {
            throw new IllegalStateException("The ledger gave no decision on a call of " + request.tool());
        }
        return answer;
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
