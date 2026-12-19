package dev.asf.changedelivery.core.application.findauthors;

import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAuthorsQueryHandler extends DomainQueryHandler<FindAuthorsQuery, List<String>> {

    private final ChangeSetRepository changeSets;

    public FindAuthorsQueryHandler(ChangeSetRepository changeSets) {
        this.changeSets = changeSets;
    }

    @Override
    public DomainQueryResponse<List<String>> handle(FindAuthorsQuery query) {
        var authors = changeSets
                .find(query.workItemId())
                .map(changeSet -> changeSet.follow().authors().stream().sorted().toList())
                .orElse(List.of());
        return DomainQueryResponse.sucessResponse(authors);
    }
}
