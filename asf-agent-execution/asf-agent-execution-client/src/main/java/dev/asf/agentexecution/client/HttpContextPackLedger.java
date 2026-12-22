package dev.asf.agentexecution.client;

import dev.asf.agentexecution.api.ContextPackLedger;
import dev.asf.agentexecution.api.ContextPackReport;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

public class HttpContextPackLedger implements ContextPackLedger {

    private final RestClient http;

    public HttpContextPackLedger(RestClient http) {
        this.http = http;
    }

    @Override
    public boolean record(ContextPackReport report) {
        return http.post()
                .uri("/runs/{id}/attempts/{attempt}/context-pack", report.runId().value(), report.attempt())
                .body(report)
                .retrieve()
                .onStatus(HttpStatus.CONFLICT::equals, (_, _) -> {})
                .toBodilessEntity()
                .getStatusCode()
                .is2xxSuccessful();
    }
}
