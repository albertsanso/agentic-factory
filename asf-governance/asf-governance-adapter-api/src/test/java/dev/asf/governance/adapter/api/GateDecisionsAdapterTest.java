package dev.asf.governance.adapter.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.core.GateRejection;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.DomainQuery;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.junit.jupiter.api.Test;

class GateDecisionsAdapterTest {

    private final List<DomainCommand> pushed = new ArrayList<>();
    private DomainCommandResponse answer = DomainCommandResponse.successResponse(null);
    private boolean access;

    private final CommandBus commands = new CommandBus() {
        @Override
        public DomainCommandResponse push(DomainCommand command) {
            pushed.add(command);
            return answer;
        }

        @Override
        public void registerHandler(DomainCommandHandler handler) {
            throw new UnsupportedOperationException();
        }
    };

    private final QueryBus queries = new QueryBus() {
        @Override
        @SuppressWarnings("unchecked")
        public <R> DomainQueryResponse<R> push(DomainQuery query) {
            return (DomainQueryResponse<R>) DomainQueryResponse.sucessResponse(access);
        }

        @Override
        public void registerHandler(DomainQueryHandler<?, ?> handler) {
            throw new UnsupportedOperationException();
        }
    };

    private final GateDecisionsAdapter adapter = new GateDecisionsAdapter(commands, queries);

    @Test
    void decidesNothingForSomebodyWithoutAccessAndSaysThatThereIsNoGate() {
        var approval = adapter.approve(UUID.randomUUID(), "alice", "code-owner", "digest");
        var changes = adapter.requestChanges(UUID.randomUUID(), "alice", "code-owner", "digest", "no");

        assertEquals(GateRejection.NOT_FOUND.message(), approval.refusal());
        assertEquals(GateRejection.NOT_FOUND.message(), changes.refusal());
        assertTrue(pushed.isEmpty());
    }

    @Test
    void saysWhatGovernanceAnswers() {
        access = true;
        assertTrue(adapter.approve(UUID.randomUUID(), "alice", "code-owner", "digest").recorded());

        answer = DomainCommandResponse.failResponse(GateRejection.CLOSED);
        assertEquals(
                GateRejection.CLOSED.message(),
                adapter.approve(UUID.randomUUID(), "alice", "code-owner", "digest").refusal());
        assertEquals(2, pushed.size());
    }
}
