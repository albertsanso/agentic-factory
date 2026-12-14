package dev.asf.llmgateway.core.application.completeconversation;

import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.port.ModelProvider;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Chooses the model for each request and records what the call used. All requests share one route until
 * routing by role is added.
 */
public class CompleteConversationCommandHandler extends DomainCommandHandler<CompleteConversationCommand> {

    private final ModelProvider provider;
    private final ModelRoute route;

    private final UsageRecorder usage;

    public CompleteConversationCommandHandler(ModelProvider provider, ModelRoute route, UsageRecorder usage) {
        this.provider = provider;
        this.route = route;
        this.usage = usage;
    }

    @Override
    public DomainCommandResponse handle(CompleteConversationCommand command) {
        var runId = command.request().runId();
        try {
            var answer = provider.complete(route, command.request());
            usage.record(runId, answer.usages());
            return DomainCommandResponse.successResponse(answer);
        } catch (ModelFailure e) {
            // An answer that broke off is billed for what it used.
            if (!e.usages().isEmpty()) {
                usage.record(runId, e.usages());
            }
            throw e;
        }
    }
}
