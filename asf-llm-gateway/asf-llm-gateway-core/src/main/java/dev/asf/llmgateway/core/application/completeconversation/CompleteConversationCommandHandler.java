package dev.asf.llmgateway.core.application.completeconversation;

import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.port.ModelProvider;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Refuses a call of a run without budget, chooses the model and records what the call used. All requests share one route until
 * routing by role is added.
 */
public class CompleteConversationCommandHandler extends DomainCommandHandler<CompleteConversationCommand> {

    private final ModelProvider provider;
    private final ModelRoute route;

    private final UsageRecorder usage;

    private final RunAllowance allowance;

    public CompleteConversationCommandHandler(
            ModelProvider provider, ModelRoute route, UsageRecorder usage, RunAllowance allowance) {
        this.provider = provider;
        this.route = route;
        this.usage = usage;
        this.allowance = allowance;
    }

    @Override
    public DomainCommandResponse handle(CompleteConversationCommand command) {
        var runId = command.request().runId();
        allowance.require(runId);
        try {
            var answer = provider.complete(route, command.request());
            allowance.spent(runId, usage.record(runId, answer.usages()));
            return DomainCommandResponse.successResponse(answer);
        } catch (ModelFailure e) {
            // An answer that broke off is billed for what it used.
            if (!e.usages().isEmpty()) {
                allowance.spent(runId, usage.record(runId, e.usages()));
            }
            throw e;
        }
    }
}
