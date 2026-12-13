package dev.asf.llmgateway.rest;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.application.completeconversation.CompleteConversationCommand;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CompletionController {

    private final CommandBus commands;

    public CompletionController(CommandBus commands) {
        this.commands = commands;
    }

    @PostMapping("/completions")
    public Completion complete(@RequestBody CompletionRequest request) {
        var response = commands.push(new CompleteConversationCommand(Contract.modelRequest(request)));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return Contract.completion((ModelAnswer) response.getResponse());
    }

    /** 503 tells the caller that a later retry may succeed. */
    @ExceptionHandler
    ProblemDetail onFailure(ModelFailure e) {
        var status = e.isRetryable() ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.BAD_GATEWAY;
        return ProblemDetail.forStatusAndDetail(status, e.getMessage());
    }
}
