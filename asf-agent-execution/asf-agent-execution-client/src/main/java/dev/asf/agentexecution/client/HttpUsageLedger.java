package dev.asf.agentexecution.client;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.agentexecution.api.UsageLedger;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

public class HttpUsageLedger implements UsageLedger {

    private final RestClient http;

    public HttpUsageLedger(RestClient http) {
        this.http = http;
    }

    @Override
    public boolean record(ModelCallUsage call) {
        return http.put()
                .uri("/runs/{id}/model-calls/{callId}", call.runId(), call.callId())
                .body(call)
                .retrieve()
                .onStatus(HttpStatus.NOT_FOUND::equals, (_, _) -> {})
                .toBodilessEntity()
                .getStatusCode()
                .is2xxSuccessful();
    }
}
