package dev.asf.llmgateway.rest;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.core.BudgetUsedUp;
import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.application.completeconversation.CompleteConversationCommand;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import jakarta.servlet.http.HttpServletResponse;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

@RestController
public class CompletionController {

    private static final Logger log = LoggerFactory.getLogger(CompletionController.class);

    private final CommandBus commands;
    private final JsonMapper json;
    private final HeartbeatInterval heartbeat;

    public CompletionController(CommandBus commands, JsonMapper json, HeartbeatInterval heartbeat) {
        this.commands = commands;
        this.json = json;
        this.heartbeat = heartbeat;
    }

    /**
     * A caller that accepts {@code text/event-stream} gets one if the call is not over after the first heartbeat
     * interval: status 200, comment lines, then one event, {@code completion} with the answer or {@code problem}
     * with the status that the call would have had. Returns null after a stream. Otherwise the answer and failures
     * have their own status and JSON.
     */
    @PostMapping("/completions")
    public Completion complete(
            @RequestBody CompletionRequest request,
            @RequestHeader(name = HttpHeaders.ACCEPT, required = false) String accept,
            HttpServletResponse response) {
        if (accept == null || !accept.contains(MediaType.TEXT_EVENT_STREAM_VALUE)) {
            return answer(request);
        }
        var stream = new EventStream(response, heartbeat.duration());
        Completion completion;
        try {
            completion = answer(request);
        } catch (RuntimeException e) {
            if (!stream.end()) {
                throw e;
            }
            stream.send("problem", json.writeValueAsString(problem(e)));
            return null;
        } catch (Error e) {
            // A stream without a last event tells the caller to try again.
            stream.end();
            throw e;
        }
        if (!stream.end()) {
            return completion;
        }
        stream.send("completion", json.writeValueAsString(completion));
        return null;
    }

    private Completion answer(CompletionRequest request) {
        var response = commands.push(new CompleteConversationCommand(Contract.modelRequest(request)));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return Contract.completion((ModelAnswer) response.getResponse());
    }

    private ProblemDetail problem(RuntimeException e) {
        return switch (e) {
            case BudgetUsedUp usedUp -> onUsedUpBudget(usedUp);
            case ModelFailure failure -> onFailure(failure);
            default -> {
                log.error("A model call failed unexpectedly", e);
                yield ProblemDetail.forStatus(HttpStatus.INTERNAL_SERVER_ERROR);
            }
        };
    }

    /** 402 tells the caller that only a person can help, by raising the budget. */
    @ExceptionHandler
    ProblemDetail onUsedUpBudget(BudgetUsedUp e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.PAYMENT_REQUIRED, e.getMessage());
    }

    /** 503 tells the caller that a later retry may succeed. */
    @ExceptionHandler
    ProblemDetail onFailure(ModelFailure e) {
        var status = e.isRetryable() ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.BAD_GATEWAY;
        return ProblemDetail.forStatusAndDetail(status, e.getMessage());
    }
}
