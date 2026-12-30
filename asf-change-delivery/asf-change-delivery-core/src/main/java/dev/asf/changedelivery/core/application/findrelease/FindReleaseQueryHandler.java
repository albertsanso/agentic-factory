package dev.asf.changedelivery.core.application.findrelease;

import dev.asf.changedelivery.core.ReleaseDetails;
import dev.asf.changedelivery.core.ReleaseReader;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReleaseQueryHandler extends DomainQueryHandler<FindReleaseQuery, ReleaseDetails> {

    private final ReleaseRepository releases;
    private final ReleaseReader reader;

    public FindReleaseQueryHandler(ReleaseRepository releases, ReleaseReader reader) {
        this.releases = releases;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<ReleaseDetails> handle(FindReleaseQuery query) {
        return releases.find(query.project(), query.number())
                .map(release -> DomainQueryResponse.sucessResponse(reader.of(release)))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
