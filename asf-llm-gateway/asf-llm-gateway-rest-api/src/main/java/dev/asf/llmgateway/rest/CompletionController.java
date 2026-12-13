package dev.asf.llmgateway.rest;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.LlmApi;
import dev.asf.llmgateway.api.LlmException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CompletionController {

    private final LlmApi llm;

    public CompletionController(LlmApi llm) {
        this.llm = llm;
    }

    @PostMapping("/completions")
    public Completion complete(@RequestBody CompletionRequest request) {
        return llm.complete(request);
    }

    /** 503 tells the caller that a later retry may succeed. */
    @ExceptionHandler
    ProblemDetail onFailure(LlmException e) {
        var status = e.isRetryable() ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.BAD_GATEWAY;
        return ProblemDetail.forStatusAndDetail(status, e.getMessage());
    }
}
