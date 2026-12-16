package dev.asf.llmgateway.core.application.completeconversation;

import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.port.ModelProvider;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Refuses a call of a run without budget, sends it to the model of the run's agent version and records what the
 * call used. The output limit is the same for every run: it protects the gateway.
 */
public class CompleteConversationCommandHandler extends DomainCommandHandler<CompleteConversationCommand> {

    private final ModelProvider provider;
    private final int maxOutputTokens;

    private final UsageRecorder usage;

    private final RunAllowance allowance;

    public CompleteConversationCommandHandler(
            ModelProvider provider, int maxOutputTokens, UsageRecorder usage, RunAllowance allowance) {
        this.provider = provider;
        this.maxOutputTokens = maxOutputTokens;
        this.usage = usage;
        this.allowance = allowance;
    }

    @Override
    public DomainCommandResponse handle(CompleteConversationCommand command) {
        var runId = command.request().runId();
        var chosen = allowance.require(runId);
        var route = new ModelRoute(chosen.model(), chosen.effort(), maxOutputTokens);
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
