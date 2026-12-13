package dev.asf.llmgateway.client;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.LlmApi;
import dev.asf.llmgateway.api.LlmException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

public class HttpLlmClient implements LlmApi {

    private final RestClient http;

    public HttpLlmClient(RestClient http) {
        this.http = http;
    }

    @Override
    public Completion complete(CompletionRequest request) {
        try {
            return http.post().uri("/completions").body(request).retrieve().body(Completion.class);
        } catch (RestClientResponseException e) {
            var problem = e.getResponseBodyAs(ProblemDetail.class);
            var message = problem == null || problem.getDetail() == null ? e.getMessage() : problem.getDetail();
            throw new LlmException(message, e.getStatusCode().isSameCodeAs(HttpStatus.SERVICE_UNAVAILABLE), e);
        } catch (ResourceAccessException e) {
            throw new LlmException("LLM gateway not reachable: " + e.getMessage(), true, e);
        }
    }
}
