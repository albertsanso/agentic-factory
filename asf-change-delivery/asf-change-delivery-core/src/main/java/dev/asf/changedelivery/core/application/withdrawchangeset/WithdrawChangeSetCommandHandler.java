package dev.asf.changedelivery.core.application.withdrawchangeset;

import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.Withdrawal;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Marks the change set withdrawn first, so that a delivery that is still running sees it and closes what it
 * opens. Then it removes what is on the platform, which is also what a repeated call does.
 */
public class WithdrawChangeSetCommandHandler extends DomainCommandHandler<WithdrawChangeSetCommand> {

    private final ChangeSetRepository changeSets;
    private final DeliveryTargets targets;
    private final SourceHost host;

    private final ReviewRepository reviews;

    public WithdrawChangeSetCommandHandler(
            ChangeSetRepository changeSets, DeliveryTargets targets, SourceHost host, ReviewRepository reviews) {
        this.reviews = reviews;
        this.changeSets = changeSets;
        this.targets = targets;
        this.host = host;
    }

    private DiagnosisRepository diagnoses;

    /** With the diagnoses of failed builds, which a cancel withdraws too. */
    public WithdrawChangeSetCommandHandler diagnoses(DiagnosisRepository repository) {
        this.diagnoses = repository;
        return this;
    }

    @Override
    public DomainCommandResponse handle(WithdrawChangeSetCommand command) {
        var id = command.workItemId();
        // A review that is not posted yet is not posted any more.
        reviews.update(id, PullRequestReview::withdraw, () -> {});
        if (diagnoses != null) {
            diagnoses.update(id, BuildDiagnosis::withdraw, () -> {});
        }
        changeSets.update(id, ChangeSet::withdraw);
        var changeSet = changeSets.find(id).orElse(null);
        if (changeSet != null && changeSet.status() == ChangeSetStatus.WITHDRAWN && changeSet.commit() != null) {
            // Something may be on the platform; withdrawing what is not there does nothing.
            targets.find(changeSet.repository()).ifPresent(target -> {
                try {
                    var credential = host.credential(target.github());
                    Withdrawal.withdraw(host, credential, target.github(), changeSet);
                } catch (DeliveryRefused e) {
                    // Without access nothing more can be done, and the work item is cancelled in any case.
                }
            });
        }
        return DomainCommandResponse.successResponse(id);
    }
}
