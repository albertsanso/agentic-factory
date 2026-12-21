package dev.asf.quality.core.application.findlatestverifications;

import dev.asf.quality.core.VerificationDetails;
import dev.asf.quality.core.VerificationHistory;
import dev.asf.quality.core.domain.model.VerificationStatus;
import java.util.LinkedHashMap;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindLatestVerificationsQueryHandler
        extends DomainQueryHandler<FindLatestVerificationsQuery, List<VerificationDetails>> {

    private final VerificationHistory history;

    public FindLatestVerificationsQueryHandler(VerificationHistory history) {
        this.history = history;
    }

    @Override
    public DomainQueryResponse<List<VerificationDetails>> handle(FindLatestVerificationsQuery query) {
        var latest = new LinkedHashMap<String, VerificationDetails>();
        history.of(query.workItemId()).stream()
                .filter(v -> v.status() == VerificationStatus.PASSED || v.status() == VerificationStatus.FAILED)
                .forEach(v -> {
                    latest.remove(v.stage());
                    latest.put(v.stage(), v);
                });
        return DomainQueryResponse.sucessResponse(List.copyOf(latest.values()));
    }
}
