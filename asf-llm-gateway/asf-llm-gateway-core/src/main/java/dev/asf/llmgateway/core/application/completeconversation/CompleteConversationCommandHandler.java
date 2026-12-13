package dev.asf.llmgateway.core.application.completeconversation;

import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.port.ModelProvider;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Chooses the model for each request. All requests share one route until routing by role is added. */
public class CompleteConversationCommandHandler extends DomainCommandHandler<CompleteConversationCommand> {

    private final ModelProvider provider;
    private final ModelRoute route;

    public CompleteConversationCommandHandler(ModelProvider provider, ModelRoute route) {
        this.provider = provider;
        this.route = route;
    }

    @Override
    public DomainCommandResponse handle(CompleteConversationCommand command) {
        return DomainCommandResponse.successResponse(provider.complete(route, command.request()));
    }
}
