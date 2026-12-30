package dev.asf.changedelivery.core.application.findworkitemrelease;

import dev.asf.changedelivery.core.ReleaseDetails;
import dev.asf.changedelivery.core.ReleaseReader;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkItemReleaseQueryHandler extends DomainQueryHandler<FindWorkItemReleaseQuery, ReleaseDetails> {

    private final ReleaseRepository releases;
    private final ReleaseReader reader;

    public FindWorkItemReleaseQueryHandler(ReleaseRepository releases, ReleaseReader reader) {
        this.releases = releases;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<ReleaseDetails> handle(FindWorkItemReleaseQuery query) {
        return releases.all(query.project()).stream()
                .filter(release -> release.state() != ReleaseState.CANCELLED)
                .filter(release -> release.workItems().contains(query.workItemId()))
                .findFirst()
                .map(release -> DomainQueryResponse.sucessResponse(reader.of(release)))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
