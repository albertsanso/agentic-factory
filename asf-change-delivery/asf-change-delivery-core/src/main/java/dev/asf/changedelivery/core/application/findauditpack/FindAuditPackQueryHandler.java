package dev.asf.changedelivery.core.application.findauditpack;

import dev.asf.changedelivery.core.AuditPackDetails;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.Collections;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Operators, auditors and those with an approver role of the release in the project get the whole pack. */
public class FindAuditPackQueryHandler extends DomainQueryHandler<FindAuditPackQuery, AuditPackDetails> {

    private final ReleaseRepository releases;
    private final AuditPackRepository packs;
    private final Projects projects;

    public FindAuditPackQueryHandler(ReleaseRepository releases, AuditPackRepository packs, Projects projects) {
        this.releases = releases;
        this.packs = packs;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<AuditPackDetails> handle(FindAuditPackQuery query) {
        var release = releases.find(query.project(), query.number()).orElse(null);
        if (release == null
                || release.state() == ReleaseState.DRAFT
                || release.state() == ReleaseState.CANCELLED) {
            return DomainQueryResponse.failResponse(null);
        }
        var submission = release.submission().orElseThrow();
        if (submission.auditPackId() == null) {
            return DomainQueryResponse.failResponse(null);
        }
        // Those who see every project are the operators and auditors.
        if (query.wholePack()
                && !projects.accessOf(query.user()).every()
                && Collections.disjoint(
                        projects.approverRolesOf(query.user(), query.project()), submission.requiredRoles())) {
            throw ReleaseRefusedException.forbidden(
                    "Only operators, auditors and approvers of the release get its audit pack");
        }
        return DomainQueryResponse.sucessResponse(new AuditPackDetails(
                submission.auditPackId(), release.version(), packs.names(submission.auditPackId())));
    }
}
