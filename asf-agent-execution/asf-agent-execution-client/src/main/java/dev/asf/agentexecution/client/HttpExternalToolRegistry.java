package dev.asf.agentexecution.client;

import dev.asf.agentexecution.api.ExternalToolDefinition;
import dev.asf.agentexecution.api.ExternalToolRegistry;
import dev.asf.agentexecution.api.ToolServerObservation;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

public class HttpExternalToolRegistry implements ExternalToolRegistry {

    private final RestClient http;

    public HttpExternalToolRegistry(RestClient http) {
        this.http = http;
    }

    @Override
    public void observe(ToolServerObservation observation) {
        http.put()
                .uri("/tool-servers/{server}/observation", observation.server())
                .body(observation)
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public Optional<ExternalToolDefinition> definition(String digest) {
        return Optional.ofNullable(http.get()
                .uri("/external-tool-definitions/{digest}", digest)
                .retrieve()
                .onStatus(HttpStatus.NOT_FOUND::equals, (_, _) -> {})
                .body(ExternalToolDefinition.class))
                .filter(definition -> definition.name() != null);
    }
}
