package dev.asf.changedelivery.adapter.api;

import dev.asf.changedelivery.api.ReleaseSignOffs;
import dev.asf.changedelivery.core.ReleaseWaiting;
import dev.asf.changedelivery.core.application.findreleasesignoff.FindReleaseSignOffQuery;
import java.util.Collection;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

public class ReleaseSignOffsAdapter implements ReleaseSignOffs {

    private final QueryBus queries;

    public ReleaseSignOffsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<SignOff> find(String project, int number, Collection<String> users) {
        DomainQueryResponse<ReleaseWaiting> response =
                queries.push(new FindReleaseSignOffQuery(project, number, users));
        return response.isSuccess()
                ? Optional.of(response.getResponse()).map(waiting -> new SignOff(
                        waiting.version(), waiting.waiting(), waiting.needsSignature(), waiting.submittedAt(),
                        waiting.deciders()))
                : Optional.empty();
    }
}
