package dev.asf.agentexecution.core.application.findexternaltools;

import dev.asf.agentexecution.core.ExternalToolList;
import dev.asf.agentexecution.core.ExternalToolOffers;
import dev.asf.agentexecution.core.domain.model.ExternalTool;
import dev.asf.agentexecution.core.domain.model.ToolDefinitionContent;
import dev.asf.agentexecution.core.domain.model.ToolServerContact;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.toolgateway.api.ExternalToolName;
import dev.asf.toolgateway.api.ToolServer;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindExternalToolsQueryHandler extends DomainQueryHandler<FindExternalToolsQuery, ExternalToolList> {

    private final ExternalTools tools;
    private final ExternalToolOffers offers;

    public FindExternalToolsQueryHandler(ExternalTools tools, ExternalToolOffers offers) {
        this.tools = tools;
        this.offers = offers;
    }

    @Override
    public DomainQueryResponse<ExternalToolList> handle(FindExternalToolsQuery query) {
        var seen = tools.all().stream().collect(Collectors.toMap(ExternalTool::joinedName, Function.identity()));
        var contacts = tools.contacts().stream()
                .collect(Collectors.toMap(ToolServerContact::server, Function.identity()));
        return DomainQueryResponse.sucessResponse(new ExternalToolList(offers.servers().byName().values().stream()
                .map(server -> server(server, contacts.get(server.name()), seen))
                .toList()));
    }

    private ExternalToolList.Server server(
            ToolServer server, ToolServerContact contact, Map<String, ExternalTool> seen) {
        return new ExternalToolList.Server(
                server.name(),
                contact == null ? null : contact.lastContact(),
                contact == null ? null : contact.problem(),
                server.tools().stream()
                        .map(tool -> new ExternalToolName(server.name(), tool).joined())
                        .sorted()
                        .map(name -> tool(name, seen.get(name)))
                        .toList());
    }

    private ExternalToolList.Tool tool(String name, ExternalTool tool) {
        var reason = offers.of(List.of(name), List.of()).getFirst().withheld();
        if (tool == null) {
            return new ExternalToolList.Tool(name, null, reason, null, null);
        }
        var approval = tool.approval();
        var withdrawal = tool.withdrawal();
        return new ExternalToolList.Tool(
                name,
                tool.state(),
                reason,
                approval == null
                        ? null
                        : new ExternalToolList.Approved(
                                definition(approval.digest()), approval.by(), approval.at(), approval.reason(),
                                withdrawal == null ? null : withdrawal.by(),
                                withdrawal == null ? null : withdrawal.at(),
                                withdrawal == null ? null : withdrawal.reason()),
                new ExternalToolList.Present(definition(tool.seenDigest()), tool.seenAt()));
    }

    private ExternalToolList.Definition definition(String digest) {
        var found = tools.definition(digest)
                .orElseThrow(() -> new IllegalStateException("No definition " + digest));
        return new ExternalToolList.Definition(
                found.digest(), found.description(), found.inputSchema(), found.readOnlyHint());
    }
}
